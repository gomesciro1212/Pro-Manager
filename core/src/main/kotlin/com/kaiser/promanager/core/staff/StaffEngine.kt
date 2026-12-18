package com.kaiser.promanager.core.staff

import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.ScoutQualityBands
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.ScoutState
import com.kaiser.promanager.core.model.StaffClubMemory
import com.kaiser.promanager.core.model.StaffMember
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.StaffState
import com.kaiser.promanager.core.model.toScoutSpecialty
import com.kaiser.promanager.core.model.toStaffSpecialty
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.rng.SplitMix64
import com.kaiser.promanager.core.scouting.ScoutingEngine
import com.kaiser.promanager.core.text.PtBrFormat
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Comissão técnica completa: inicialização, mercado de candidatos,
 * contratar/demitir/renovar validados, custo semanal, efeitos
 * quantificados, expiração de contrato e plano de contratação da CPU.
 *
 * Contrato com o coordenador (integração com `CareerState`/save/progressão
 * é dele; este motor é puro sobre [StaffState]):
 *
 * 1. Criação do mundo: [initializeClubStaff] por clube (reputação +
 *    [ClubDevelopmentState] existente), sem sobrescrever clube que já tem
 *    comissão. Depois sincronize os espelhos: [developmentQualities] para
 *    `ClubDevelopmentState` e [scoutStatesOf] para `ScoutingState`.
 * 2. Comandos do usuário e da CPU são os mesmos ([hire], [fire],
 *    [renew]): erro tipado, estado intacto em erro. Orçamento disponível
 *    e margem salarial semanal entram como [StaffBudgetInput] — quem lê
 *    `FinanceEngine.availableTransferBudgetEur`/`wageMarginWeeklyEur` é o
 *    coordenador, descontando a folha de staff já comprometida da margem
 *    se ela ainda não estiver no teto de folha.
 * 3. Dinheiro sai como [StaffLedgerEffect] assinado com chave idempotente
 *    sugerida: lance cada efeito uma vez no ledger financeiro único
 *    (`FinanceEngine.post`, tipo [FinanceEntryType.STAFF_WAGES]). A folha
 *    semanal é [weeklyWageLedgerEffect] por clube na segunda-feira.
 *    Atenção ao custo de base existente: `AcademyEngine.
 *    weeklyAcademyCostEur` já inclui `youthCoachQuality * 15` como
 *    comissão de base — ao ligar a folha de staff, retire esse componente
 *    de lá para o diretor de base não ser cobrado duas vezes. O mesmo
 *    vale para o salário de olheiro, que hoje o scout cobra sozinho:
 *    com a comissão ligada, quem cobra é a folha de staff.
 * 4. Efeitos são funções puras em milésimos (1000 = neutro, qualidade 60
 *    = neutro, vaga aberta = qualidade [VACANT_QUALITY]). Onde o motor
 *    existente já consome a qualidade sincronizada (treino usa
 *    auxiliar/preparador/base nas fórmulas dele), não aplique o
 *    multiplicador daqui no mesmo canal — escolha um caminho por canal.
 *    Os canais novos sem consumidor atual são médico, goleiros, coesão,
 *    fornada e realização de potencial.
 * 5. CPU: [planCpuStaff] é puro; [applyCpuStaffPlan] executa pelos
 *    mesmos comandos e carimba a memória de cooldown mesmo com plano
 *    vazio — é o carimbo que impede revisão/troca toda semana.
 * 6. Rollover de temporada: [expireContracts] remove vencidos e devolve
 *    eventos estruturados; olheiro expirado também precisa sair do
 *    espelho de scout e ter missão encerrada pelo coordenador.
 *
 * Determinístico: sem `kotlin.random`, sorteio só pelo RNG próprio com
 * seed explícita; datas `epochDay`, dinheiro `Long` em euros.
 */

// ----------------------------------------------------------------------
// Tipos de comando
// ----------------------------------------------------------------------

/**
 * Candidato a uma vaga, como vem do mercado ([StaffEngine.candidateMarket])
 * ou montado pela UI. É DTO de comando: pode vir fora da faixa, quem
 * valida com erro tipado é [StaffEngine.hire] — por isso quase nenhum
 * `require` aqui. [candidateId] vazio pede ID gerado pelo motor na
 * contratação; preenchido, vira o ID estável do membro.
 */
data class StaffCandidate(
    val candidateId: String = "",
    val role: StaffRole,
    val name: String,
    val quality: Int,
    val specialty: StaffSpecialty = StaffSpecialty.GENERAL,
    /** Salário semanal pedido, em euros. */
    val weeklyWageEur: Long,
    /** Luvas de assinatura; `null` = regra do motor (2 semanas de salário). */
    val signingBonusEur: Long? = null,
    /** Só olheiro: nível 1..5 e região, nos termos de [ScoutState]. */
    val scoutLevel: Int? = null,
    val regionCode: String? = null,
) {
    /** Luvas efetivas que a contratação cobra do orçamento. */
    val effectiveSigningBonusEur: Long
        get() = signingBonusEur ?: weeklyWageEur * StaffEngine.SIGNING_BONUS_WEEKS
}

/**
 * Dinheiro disponível para um comando, lido pelo coordenador das
 * finanças do clube. Valores podem ser negativos (clube no vermelho):
 * comando que precisa de dinheiro falha com erro tipado, demissão não é
 * bloqueada por caixa — indenização pode negativar o saldo e a escada
 * de saúde financeira trata a consequência.
 */
data class StaffBudgetInput(
    val clubId: ClubId,
    /** Orçamento livre para gasto imediato (luvas/indenização/bônus). */
    val availableBudgetEur: Long,
    /** Margem semanal livre da folha para salário novo/aumento. */
    val wageMarginWeeklyEur: Long,
)

enum class StaffLedgerEffectKind {
    SIGNING_BONUS,
    SEVERANCE,
    RENEWAL_BONUS,
    WEEKLY_WAGES,
}

/**
 * Um lançamento que o coordenador deve fazer no ledger financeiro único.
 * [amountEur] é assinado (negativo = custo) e [suggestedKey] é a chave
 * idempotente do lançamento.
 */
data class StaffLedgerEffect(
    val kind: StaffLedgerEffectKind,
    val clubId: ClubId,
    val staffId: String?,
    val role: StaffRole?,
    val epochDay: Long,
    val amountEur: Long,
    val suggestedKey: String,
    val detail: String,
) {
    val financeEntryType: FinanceEntryType get() = FinanceEntryType.STAFF_WAGES
}

/** Por que um comando de staff foi rejeitado. Erro tipado, nunca exceção. */
sealed interface StaffError {
    val message: String

    data class InvalidName(val name: String) : StaffError {
        override val message: String get() = "Nome do membro da comissão vazio."
    }

    data class InvalidQuality(val quality: Int) : StaffError {
        override val message: String get() = "Qualidade fora de 1..100: $quality."
    }

    data class InvalidSpecialty(val role: StaffRole, val specialty: StaffSpecialty) :
        StaffError {
        override val message: String
            get() = "Especialidade $specialty inválida para $role."
    }

    data class InvalidScoutLevel(val level: Int?) : StaffError {
        override val message: String get() = "Nível de olheiro fora de 1..5: $level."
    }

    data class ScoutQualityOutOfBand(val level: Int, val quality: Int) : StaffError {
        override val message: String
            get() = "Qualidade $quality fora da faixa do olheiro nível $level " +
                "(${ScoutQualityBands.minQuality(level)}.." +
                "${ScoutQualityBands.maxQuality(level)})."
    }

    data class InvalidRegion(val regionCode: String?) : StaffError {
        override val message: String get() = "Região de olheiro inválida: '$regionCode'."
    }

    data class UnexpectedScoutFields(val role: StaffRole) : StaffError {
        override val message: String
            get() = "$role não carrega nível/região de olheiro."
    }

    data class InvalidWage(val weeklyWageEur: Long) : StaffError {
        override val message: String
            get() = "Salário semanal deve ser positivo: $weeklyWageEur."
    }

    /** Salário abaixo do piso de mercado para a qualidade: ninguém aceita. */
    data class WageBelowMarket(
        val offeredWeeklyWageEur: Long,
        val minimumWeeklyWageEur: Long,
    ) : StaffError {
        override val message: String
            get() = "Salário ${PtBrFormat.eur(offeredWeeklyWageEur)}/semana abaixo do piso de mercado " +
                "${PtBrFormat.eur(minimumWeeklyWageEur)}/semana para esta qualidade."
    }

    data class InvalidSigningBonus(val signingBonusEur: Long) : StaffError {
        override val message: String get() = "Luvas negativas: $signingBonusEur."
    }

    data class InvalidContractSeasons(val seasons: Int) : StaffError {
        override val message: String get() = "Contrato fora de 1..5 temporadas: $seasons."
    }

    data class InvalidDate(val detail: String) : StaffError {
        override val message: String get() = detail
    }

    /** Papel de vaga única já ocupado: demita o titular antes (indenização explícita). */
    data class RoleOccupied(
        val clubId: ClubId,
        val role: StaffRole,
        val incumbentId: String,
        val incumbentName: String,
    ) : StaffError {
        override val message: String
            get() = "Vaga de $role do clube ${clubId.value} ocupada por " +
                "$incumbentName ($incumbentId); demita antes de contratar."
    }

    data class ScoutCapReached(val clubId: ClubId, val cap: Int) : StaffError {
        override val message: String
            get() = "Clube ${clubId.value} já tem o teto de $cap olheiros."
    }

    data class AlreadyEmployed(val staffId: String, val clubId: ClubId) : StaffError {
        override val message: String
            get() = "Staff $staffId já está empregado no clube ${clubId.value}."
    }

    data class StaffNotFound(val staffId: String) : StaffError {
        override val message: String get() = "Staff desconhecido: $staffId."
    }

    data class StaffNotInClub(val staffId: String, val clubId: ClubId) : StaffError {
        override val message: String
            get() = "Staff $staffId não pertence ao clube ${clubId.value}."
    }

    data class InsufficientBudget(
        val requiredEur: Long,
        val availableEur: Long,
    ) : StaffError {
        override val message: String
            get() = "Orçamento insuficiente: precisa ${PtBrFormat.eur(requiredEur)}, livre ${PtBrFormat.eur(availableEur)}."
    }

    data class InsufficientWageMargin(
        val requiredWeeklyEur: Long,
        val marginWeeklyEur: Long,
    ) : StaffError {
        override val message: String
            get() = "Margem salarial insuficiente: precisa ${PtBrFormat.eur(requiredWeeklyEur)}/semana, " +
                "margem ${PtBrFormat.eur(marginWeeklyEur)}/semana."
    }

    data class WageDecreaseNotAllowed(
        val currentWeeklyWageEur: Long,
        val offeredWeeklyWageEur: Long,
    ) : StaffError {
        override val message: String
            get() = "Renovação não reduz salário: atual ${PtBrFormat.eur(currentWeeklyWageEur)}/semana, " +
                "oferecido ${PtBrFormat.eur(offeredWeeklyWageEur)}/semana."
    }

    data class ContractAlreadyExpired(
        val staffId: String,
        val contractUntilSeasonYear: Int,
        val seasonYear: Int,
    ) : StaffError {
        override val message: String
            get() = "Contrato de $staffId venceu em $contractUntilSeasonYear " +
                "(temporada corrente $seasonYear); contrate de novo pelo mercado."
    }

    data class BudgetClubMismatch(val clubId: ClubId, val budgetClubId: ClubId) :
        StaffError {
        override val message: String
            get() = "Orçamento do clube ${budgetClubId.value} usado em comando " +
                "do clube ${clubId.value}."
    }

    /** Plano da CPU aplicado dentro do cooldown ou fora da revisão planejada. */
    data class CpuCooldown(val clubId: ClubId, val nextReviewEpochDay: Long) : StaffError {
        override val message: String
            get() = "CPU do clube ${clubId.value} em espera de comissão até o " +
                "epochDay $nextReviewEpochDay."
    }
}

/** Resultado de comando: sucesso com estado novo e efeitos, ou erro tipado. */
sealed interface StaffCommandResult {
    data class Success(
        val state: StaffState,
        /** Lançamentos para o ledger financeiro único, na ordem de execução. */
        val effects: List<StaffLedgerEffect> = emptyList(),
        /** Membro contratado/renovado, ou o demitido (snapshot final). */
        val member: StaffMember? = null,
        /** Indenização paga numa demissão (0 nos demais comandos). */
        val severanceEur: Long = 0L,
    ) : StaffCommandResult

    data class Failure(val error: StaffError) : StaffCommandResult
}

data class HireStaffCommand(
    val clubId: ClubId,
    val candidate: StaffCandidate,
    /** Duração do contrato, 1..5 temporadas contando a corrente. */
    val contractSeasons: Int,
    val seasonYear: Int,
    val epochDay: Long,
    val budget: StaffBudgetInput,
)

data class FireStaffCommand(
    val clubId: ClubId,
    val staffId: String,
    val seasonYear: Int,
    val epochDay: Long,
)

data class RenewStaffCommand(
    val clubId: ClubId,
    val staffId: String,
    /** Temporadas a mais sobre o fim atual, 1..5; nunca encurta. */
    val extraSeasons: Int,
    /** Novo salário semanal; não pode ser menor que o atual. */
    val newWeeklyWageEur: Long,
    val seasonYear: Int,
    val epochDay: Long,
    val budget: StaffBudgetInput,
)

/** Qualidades para [ClubDevelopmentState] (vaga aberta = [StaffEngine.VACANT_QUALITY]). */
data class StaffDevelopmentQualities(
    val assistantQuality: Int,
    val youthCoachQuality: Int,
    val fitnessCoachQuality: Int,
)

object StaffEngine {

    /** Qualidade neutra dos efeitos e das fórmulas existentes de treino/base. */
    const val NEUTRAL_QUALITY: Int = 60

    /** Qualidade efetiva de vaga aberta (interino/estrutura mínima). */
    const val VACANT_QUALITY: Int = 35

    const val MIN_CONTRACT_SEASONS: Int = 1
    const val MAX_CONTRACT_SEASONS: Int = 5
    const val WEEKS_PER_SEASON: Long = StaffMember.WEEKS_PER_SEASON

    /** Luvas padrão de contratação, em semanas do salário semanal. */
    const val SIGNING_BONUS_WEEKS: Long = 2L

    /** Bônus padrão de renovação, em semanas do novo salário semanal. */
    const val RENEWAL_BONUS_WEEKS: Long = 1L

    /** Piso de mercado: salário aceito é pelo menos esta fração da referência. */
    const val WAGE_FLOOR_MILLI: Long = 700L

    /** Teto de indenização por demissão, em semanas de salário. */
    const val SEVERANCE_MAX_WEEKS: Long = 26L

    /** Piso de indenização com contrato vigente, em semanas de salário. */
    const val SEVERANCE_MIN_WEEKS: Long = 4L

    // CPU: revisão no máximo a cada 4 semanas, troca no máximo a cada
    // 8 semanas e no máximo 3 substituições por temporada.
    const val CPU_REVIEW_COOLDOWN_DAYS: Long = 28L
    const val CPU_CHANGE_COOLDOWN_DAYS: Long = 56L
    const val CPU_MAX_CHANGES_PER_SEASON: Int = 3

    /** Tempo mínimo de casa antes de a CPU substituir alguém, em dias. */
    const val CPU_MIN_TENURE_DAYS: Long = 180L

    /** Ganho mínimo de qualidade para a CPU trocar o titular. */
    const val CPU_UPGRADE_MIN_GAIN: Int = 10

    /** Salário semanal de referência na qualidade neutra (60), por papel. */
    private fun baseWageAtNeutralEur(role: StaffRole): Long = when (role) {
        StaffRole.ASSISTANT -> 4_500L
        StaffRole.FITNESS_COACH -> 2_600L
        StaffRole.MEDICAL -> 3_000L
        StaffRole.GOALKEEPER_COACH -> 1_900L
        StaffRole.ACADEMY_DIRECTOR -> 3_000L
        // Olheiro não usa esta tabela: o salário é o do scout existente.
        StaffRole.SCOUT -> 0L
    }

    // ------------------------------------------------------------------
    // Salário de referência, luvas e indenização
    // ------------------------------------------------------------------

    /**
     * Salário semanal de referência (mercado) de um papel/qualidade.
     * Curva quadrática sobre a qualidade neutra: qualidade 90 custa 2,25x
     * a de 60, qualidade 30 custa 0,25x — melhor custa mais, sempre.
     * Especialidade não-geral tem prêmio de 8%. Arredonda para €50.
     *
     * Olheiro é exceção deliberada: o salário é exatamente
     * [ScoutingEngine.weeklyWageEur] do nível/especialidade/região, para
     * o espelho com [ScoutState] nunca divergir um euro. A qualidade fina
     * dentro da faixa do nível não muda o salário, como no scout atual.
     */
    fun referenceWeeklyWageEur(
        role: StaffRole,
        quality: Int,
        specialty: StaffSpecialty = StaffSpecialty.GENERAL,
        scoutLevel: Int? = null,
        regionCode: String? = null,
    ): Long {
        require(quality in 1..100) { "referenceWeeklyWageEur: qualidade fora de 1..100" }
        if (role.isScout) {
            val level = scoutLevel ?: ScoutQualityBands.levelForQuality(quality)
            val scoutSpecialty = specialty.toScoutSpecialty() ?: ScoutSpecialty.GENERAL
            return ScoutingEngine.weeklyWageEur(
                level, scoutSpecialty, normalizeRegion(regionCode ?: "WORLD"),
            )
        }
        val qualityMilli = quality.toLong() * quality * 1000L /
            (NEUTRAL_QUALITY.toLong() * NEUTRAL_QUALITY)
        val specialtyMilli = if (specialty == StaffSpecialty.GENERAL) 1000L else 1080L
        val raw = baseWageAtNeutralEur(role) * qualityMilli / 1000L *
            specialtyMilli / 1000L
        return max(250L, (raw + 25L) / 50L * 50L)
    }

    /** Piso salarial aceito para a qualidade (70% da referência). */
    fun minimumWeeklyWageEur(
        role: StaffRole,
        quality: Int,
        specialty: StaffSpecialty = StaffSpecialty.GENERAL,
        scoutLevel: Int? = null,
        regionCode: String? = null,
    ): Long = referenceWeeklyWageEur(role, quality, specialty, scoutLevel, regionCode) *
        WAGE_FLOOR_MILLI / 1000L

    /**
     * Indenização por demissão antes do fim do contrato: metade das
     * semanas restantes até 30 de junho de [StaffMember.
     * contractUntilSeasonYear], entre [SEVERANCE_MIN_WEEKS] e
     * [SEVERANCE_MAX_WEEKS] semanas de salário. Contrato já vencido na
     * data não gera indenização (é expiração, não demissão).
     */
    fun severanceEur(member: StaffMember, epochDay: Long): Long {
        val endEpochDay = GameDate(member.contractUntilSeasonYear, 6, 30).epochDay
        val daysRemaining = endEpochDay - epochDay
        if (daysRemaining < 0L) return 0L
        val weeksRemaining = (daysRemaining + 6L) / 7L
        val severanceWeeks = (weeksRemaining / 2L)
            .coerceIn(SEVERANCE_MIN_WEEKS, SEVERANCE_MAX_WEEKS)
        return severanceWeeks * member.weeklyWageEur
    }

    /** Salário sugerido numa renovação: nunca abaixo do atual nem da referência. */
    fun suggestedRenewalWeeklyWageEur(member: StaffMember): Long = max(
        member.weeklyWageEur,
        referenceWeeklyWageEur(
            member.role, member.quality, member.specialty,
            member.scoutLevel, member.regionCode,
        ),
    )

    // ------------------------------------------------------------------
    // Inicialização determinística por reputação
    // ------------------------------------------------------------------

    data class StaffInitializationResult(
        val state: StaffState,
        /** Membros criados nesta chamada (vazio se já havia comissão). */
        val created: List<StaffMember>,
        val alreadyInitialized: Boolean,
    )

    /**
     * Teto de qualidade inicial pela reputação: clube pequeno não nasce
     * com estrela. Reputação 30 -> 51, 50 -> 65, 70 -> 79, 90 -> 93.
     */
    fun initialQualityCeiling(reputation: Int): Int {
        require(reputation in 1..100) { "initialQualityCeiling: reputação fora de 1..100" }
        return min(95, 30 + reputation * 70 / 100)
    }

    /** Qualidade-alvo da comissão para a reputação (CPU e mercado). */
    fun targetQualityForReputation(reputation: Int): Int {
        require(reputation in 1..100) { "targetQualityForReputation: reputação fora de 1..100" }
        return (35 + reputation * 55 / 100).coerceIn(35, 90)
    }

    /** Olheiros que um clube da reputação mantém, como na IA de scout atual. */
    fun targetScoutCount(reputation: Int): Int = when {
        reputation >= 85 -> 4
        reputation >= 70 -> 3
        reputation >= 55 -> 2
        else -> 1
    }

    /**
     * Cria a comissão inicial completa de um clube: os cinco papéis de
     * vaga única e os olheiros da reputação. Auxiliar, preparador e
     * diretor de base herdam as qualidades já existentes em
     * [development] quando ele é informado (fonte atual do mundo); sem
     * ele, derivam da reputação pelas mesmas fórmulas de
     * `AcademyEngine.developmentForReputation`. Médico e treinador de
     * goleiros derivam da reputação com jitter determinístico de ±3 pela
     * [seed]. Nenhuma qualidade derivada passa do teto da reputação.
     *
     * Clube que já tem qualquer membro não é sobrescrito
     * ([StaffInitializationResult.alreadyInitialized]). IDs são
     * determinísticos por clube/papel/índice; contratos de 2..4
     * temporadas desencontrados para a comissão inteira não vencer no
     * mesmo ano. Salários são os de referência da qualidade.
     */
    fun initializeClubStaff(
        state: StaffState,
        clubId: ClubId,
        reputation: Int,
        seasonYear: Int,
        epochDay: Long,
        seed: Long,
        development: ClubDevelopmentState? = null,
        regionCode: String = "WORLD",
    ): StaffInitializationResult {
        require(reputation in 1..100) { "initializeClubStaff: reputação fora de 1..100" }
        require(seasonYear in 2000..2100) { "initializeClubStaff: seasonYear inválido" }
        require(epochDay >= 0L) { "initializeClubStaff: epochDay negativo" }
        require(isValidRegion(normalizeRegion(regionCode))) {
            "initializeClubStaff: regionCode inválido: '$regionCode'"
        }
        if (development != null) {
            require(development.clubId == clubId) {
                "initializeClubStaff: development de outro clube"
            }
        }
        if (state.membersOf(clubId).isNotEmpty()) {
            return StaffInitializationResult(state, emptyList(), alreadyInitialized = true)
        }
        val ceiling = initialQualityCeiling(reputation)
        val stream = DeterministicRng(
            SplitMix64(seed xor clubId.value * -7046029254386353131L).nextLong(),
        ).stream("staff-init")
        val usedNames = mutableSetOf<String>()

        fun jitterQuality(base: Int): Int =
            (base + stream.nextIntInRange(-3, 4)).coerceIn(20, ceiling)

        fun nextName(): String {
            var name = rollName(stream)
            var salt = 0
            while (name in usedNames && salt < 40) {
                name = rollName(stream)
                salt++
            }
            usedNames += name
            return name
        }

        fun contractSeasons(): Int = 2 + stream.nextInt(3)

        val created = mutableListOf<StaffMember>()
        val singleRoles = listOf(
            StaffRole.ASSISTANT to (development?.assistantQuality
                ?: jitterQuality(32 + reputation * 55 / 100)),
            StaffRole.FITNESS_COACH to (development?.fitnessCoachQuality
                ?: jitterQuality(30 + reputation * 50 / 100)),
            StaffRole.MEDICAL to jitterQuality(30 + reputation * 55 / 100),
            StaffRole.GOALKEEPER_COACH to jitterQuality(28 + reputation * 55 / 100),
            StaffRole.ACADEMY_DIRECTOR to (development?.youthCoachQuality
                ?: jitterQuality(30 + reputation * 55 / 100)),
        )
        for ((role, quality) in singleRoles) {
            val specialty = pickSpecialty(stream, role)
            val seasons = contractSeasons()
            created += StaffMember(
                id = "staff-init-${clubId.value}-${role.name.lowercase()}",
                clubId = clubId,
                role = role,
                name = nextName(),
                quality = quality.coerceIn(1, 100),
                specialty = specialty,
                weeklyWageEur = referenceWeeklyWageEur(role, quality, specialty),
                contractStartSeasonYear = seasonYear,
                contractUntilSeasonYear = seasonYear + seasons - 1,
                hiredEpochDay = epochDay,
            )
        }

        val scoutLevel = when {
            reputation >= 85 -> 4
            reputation >= 70 -> 3
            reputation >= 55 -> 2
            else -> 1
        }
        val scoutSpecialties = listOf(
            ScoutSpecialty.GENERAL, ScoutSpecialty.YOUTH, ScoutSpecialty.DEFENDERS,
            ScoutSpecialty.MIDFIELDERS, ScoutSpecialty.ATTACKERS,
            ScoutSpecialty.TACTICAL_FIT, ScoutSpecialty.GOALKEEPERS,
        )
        val region = normalizeRegion(regionCode)
        for (index in 0 until targetScoutCount(reputation)) {
            // Primeiro olheiro no nível da reputação; os demais um degrau
            // abaixo (mínimo 1): departamento tem chefe e apoio.
            val level = if (index == 0) scoutLevel else max(1, scoutLevel - 1)
            val quality = stream.nextIntInRange(
                ScoutQualityBands.minQuality(level),
                ScoutQualityBands.maxQuality(level) + 1,
            ).coerceAtMost(ceiling)
                .coerceAtLeast(ScoutQualityBands.minQuality(level))
            val specialty = scoutSpecialties[
                (stream.nextInt(scoutSpecialties.size) + index) % scoutSpecialties.size
                ]
            val seasons = contractSeasons()
            created += StaffMember(
                id = "staff-init-${clubId.value}-scout-${index + 1}",
                clubId = clubId,
                role = StaffRole.SCOUT,
                name = nextName(),
                quality = quality,
                specialty = specialty.toStaffSpecialty(),
                weeklyWageEur = ScoutingEngine.weeklyWageEur(level, specialty, region),
                contractStartSeasonYear = seasonYear,
                contractUntilSeasonYear = seasonYear + seasons - 1,
                hiredEpochDay = epochDay,
                scoutLevel = level,
                regionCode = region,
            )
        }

        val newState = state.copy(
            members = state.members + created.associateBy { it.id },
        )
        return StaffInitializationResult(newState, created, alreadyInitialized = false)
    }

    // ------------------------------------------------------------------
    // Mercado de candidatos
    // ------------------------------------------------------------------

    /**
     * Mercado de candidatos de um papel para um clube, determinístico por
     * [seed]/clube/papel/[seasonYear]: mesmas entradas, mesma lista, na
     * mesma ordem (melhor qualidade primeiro). A qualidade gira em torno
     * da reputação do clube — clube pequeno vê candidato bom caro no topo
     * da lista, não estrela barata — e o salário pedido é o de referência
     * da qualidade, então melhor custa mais. A lista é a leitura de
     * mercado daquele clube na temporada; contratar consome o candidato
     * pelo ID, e regenerar a lista não ressuscita quem já foi contratado
     * para outro clube porque o ID já existe no estado.
     */
    fun candidateMarket(
        seed: Long,
        clubId: ClubId,
        role: StaffRole,
        seasonYear: Int,
        reputation: Int = 50,
        count: Int = 8,
        regionCode: String = "WORLD",
    ): List<StaffCandidate> {
        require(seasonYear in 2000..2100) { "candidateMarket: seasonYear inválido" }
        require(reputation in 1..100) { "candidateMarket: reputação fora de 1..100" }
        require(count in 1..24) { "candidateMarket: count fora de 1..24: $count" }
        require(isValidRegion(normalizeRegion(regionCode))) {
            "candidateMarket: regionCode inválido: '$regionCode'"
        }
        val derivedSeed = SplitMix64(
            seed xor clubId.value * -7046029254386353131L xor
                role.ordinal.toLong() * 2685821657736338717L xor
                seasonYear.toLong() * -4658895280553007687L,
        ).nextLong()
        val stream = DeterministicRng(derivedSeed).stream("staff-market")
        val center = targetQualityForReputation(reputation)
        val usedNames = mutableSetOf<String>()
        val candidates = mutableListOf<StaffCandidate>()
        for (index in 0 until count) {
            // Escada de qualidade do topo ao fundo da lista, com jitter:
            // sempre há opção acima e abaixo do nível do clube.
            val ladderOffset = if (count == 1) {
                8
            } else {
                18 - index * 40 / (count - 1)
            }
            val quality = (center + ladderOffset + stream.nextIntInRange(-3, 4))
                .coerceIn(15, 97)
            val specialty = pickSpecialty(stream, role)
            var name = rollName(stream)
            var salt = 0
            while (name in usedNames && salt < 40) {
                name = rollName(stream)
                salt++
            }
            usedNames += name
            val scoutLevel = if (role.isScout) {
                ScoutQualityBands.levelForQuality(quality)
            } else {
                null
            }
            val region = if (role.isScout) {
                pickScoutRegion(stream, regionCode, index)
            } else {
                null
            }
            candidates += StaffCandidate(
                candidateId = "staff-cand-${clubId.value}-${role.name.lowercase()}-" +
                    "$seasonYear-${index + 1}",
                role = role,
                name = name,
                quality = quality,
                specialty = specialty,
                weeklyWageEur = referenceWeeklyWageEur(
                    role, quality, specialty, scoutLevel, region,
                ),
                scoutLevel = scoutLevel,
                regionCode = region,
            )
        }
        return candidates.sortedWith(
            compareByDescending<StaffCandidate> { it.quality }
                .thenBy { it.weeklyWageEur }
                .thenBy { it.candidateId },
        )
    }

    private fun pickSpecialty(
        stream: com.kaiser.promanager.core.rng.RngStream,
        role: StaffRole,
    ): StaffSpecialty {
        val options = role.specialties.sortedBy { it.ordinal }
        // Geral é o caso comum; especialidade é o diferencial do candidato.
        return if (stream.nextInt(100) < 45) {
            StaffSpecialty.GENERAL
        } else {
            stream.pick(options)
        }
    }

    private fun pickScoutRegion(
        stream: com.kaiser.promanager.core.rng.RngStream,
        homeRegionCode: String,
        index: Int,
    ): String {
        val home = normalizeRegion(homeRegionCode)
        val pool = listOf(home, "WORLD", "ENG", "ESP", "BRA", "GER", "ITA", "FRA", "USA")
            .distinct()
        return if (index == 0) home else stream.pick(pool)
    }

    private fun rollName(stream: com.kaiser.promanager.core.rng.RngStream): String =
        stream.pick(FIRST_NAMES) + " " + stream.pick(LAST_NAMES)

    private val FIRST_NAMES = listOf(
        "Andre", "Bruno", "Carlos", "Daniel", "Eduardo", "Fabio", "Gabriel",
        "Henrique", "Igor", "Joao", "Lucas", "Marcos", "Nicolas", "Otavio",
        "Paulo", "Rafael", "Sergio", "Tiago", "Victor", "James", "Oliver",
        "Mateo", "Lukas", "Felix", "Marco", "Alessandro", "Pierre",
        "Antoine", "Santiago", "Diego", "Fernando", "Miguel", "Ruben",
    )

    private val LAST_NAMES = listOf(
        "Almeida", "Barbosa", "Cardoso", "Dias", "Esteves", "Ferreira",
        "Gomes", "Henriques", "Ignacio", "Jardim", "Lima", "Mendes",
        "Nogueira", "Oliveira", "Pinto", "Queiroz", "Ribeiro", "Santos",
        "Teixeira", "Vieira", "Smith", "Brown", "Wilson", "Garcia",
        "Fernandez", "Muller", "Schmidt", "Rossi", "Russo", "Dubois",
        "Moreau", "Silva", "Costa", "Pereira",
    )

    // ------------------------------------------------------------------
    // Contratar / demitir / renovar (mesmas regras para jogador e CPU)
    // ------------------------------------------------------------------

    /**
     * Contrata [HireStaffCommand.candidate] para a vaga do papel.
     * Valida tudo antes de mutar: candidato coerente, contrato 1..5
     * temporadas terminando no futuro, vaga livre (1 por papel, olheiros
     * até o teto), salário no piso de mercado, luvas dentro do orçamento
     * e salário dentro da margem semanal. Em erro, o estado volta intacto
     * (o chamador nem recebe estado novo).
     */
    fun hire(state: StaffState, command: HireStaffCommand): StaffCommandResult {
        if (command.budget.clubId != command.clubId) {
            return failure(
                StaffError.BudgetClubMismatch(command.clubId, command.budget.clubId),
            )
        }
        val candidate = command.candidate
        validateCandidate(candidate)?.let { return failure(it) }
        if (command.contractSeasons !in MIN_CONTRACT_SEASONS..MAX_CONTRACT_SEASONS) {
            return failure(StaffError.InvalidContractSeasons(command.contractSeasons))
        }
        validateSeasonAndDate(command.seasonYear, command.epochDay)?.let {
            return failure(it)
        }
        val untilSeasonYear = command.seasonYear + command.contractSeasons - 1
        if (command.epochDay > GameDate(untilSeasonYear, 6, 30).epochDay) {
            return failure(
                StaffError.InvalidDate(
                    "Contrato terminaria em 30/06/$untilSeasonYear, antes da " +
                        "data da contratação.",
                ),
            )
        }
        if (candidate.candidateId.isNotBlank()) {
            val existing = state.members[candidate.candidateId]
            if (existing != null) {
                return failure(
                    StaffError.AlreadyEmployed(existing.id, existing.clubId),
                )
            }
        }
        val clubMembers = state.membersOf(command.clubId)
        if (candidate.role.isScout) {
            if (clubMembers.count { it.role.isScout } >= StaffRole.SCOUT.maxPerClub) {
                return failure(
                    StaffError.ScoutCapReached(command.clubId, StaffRole.SCOUT.maxPerClub),
                )
            }
        } else {
            val incumbent = clubMembers.firstOrNull { it.role == candidate.role }
            if (incumbent != null) {
                return failure(
                    StaffError.RoleOccupied(
                        command.clubId, candidate.role, incumbent.id, incumbent.name,
                    ),
                )
            }
        }
        val minimumWage = minimumWeeklyWageEur(
            candidate.role, candidate.quality, candidate.specialty,
            candidate.scoutLevel, candidate.regionCode,
        )
        if (candidate.weeklyWageEur < minimumWage) {
            return failure(
                StaffError.WageBelowMarket(candidate.weeklyWageEur, minimumWage),
            )
        }
        val signingBonus = candidate.effectiveSigningBonusEur
        if (signingBonus > command.budget.availableBudgetEur) {
            return failure(
                StaffError.InsufficientBudget(
                    signingBonus, command.budget.availableBudgetEur,
                ),
            )
        }
        if (candidate.weeklyWageEur > command.budget.wageMarginWeeklyEur) {
            return failure(
                StaffError.InsufficientWageMargin(
                    candidate.weeklyWageEur, command.budget.wageMarginWeeklyEur,
                ),
            )
        }

        val generatedId = candidate.candidateId.isBlank()
        val staffId = if (generatedId) {
            var sequence = state.nextStaffSequence
            while ("staff-$sequence" in state.members) sequence++
            "staff-$sequence"
        } else {
            candidate.candidateId
        }
        val member = StaffMember(
            id = staffId,
            clubId = command.clubId,
            role = candidate.role,
            name = candidate.name.trim(),
            quality = candidate.quality,
            specialty = candidate.specialty,
            weeklyWageEur = candidate.weeklyWageEur,
            contractStartSeasonYear = command.seasonYear,
            contractUntilSeasonYear = untilSeasonYear,
            hiredEpochDay = command.epochDay,
            scoutLevel = candidate.scoutLevel,
            regionCode = candidate.regionCode?.let { normalizeRegion(it) },
        )
        val effect = ledgerEffect(
            state = state,
            kind = StaffLedgerEffectKind.SIGNING_BONUS,
            member = member,
            epochDay = command.epochDay,
            amountEur = -signingBonus,
            detail = "Luvas de contratação de ${member.name} (${member.role})",
        )
        val newState = state.copy(
            members = state.members + (member.id to member),
            nextStaffSequence = if (generatedId) {
                staffId.removePrefix("staff-").toLong() + 1L
            } else {
                state.nextStaffSequence
            },
            nextEffectSequence = state.nextEffectSequence + 1L,
            clubMemory = memoryAfterChange(state, command.clubId, member.role, command.epochDay),
        )
        return StaffCommandResult.Success(newState, listOf(effect), member)
    }

    /**
     * Demite o membro e devolve a indenização como efeito de ledger
     * ([severanceEur] pela data). Não exige orçamento: demitir pode
     * negativar o caixa, e a vaga abre na hora. Quem quer trocar o
     * titular demite e contrata — os dois custos ficam visíveis, nenhum
     * escondido numa "substituição" silenciosa.
     */
    fun fire(state: StaffState, command: FireStaffCommand): StaffCommandResult {
        validateSeasonAndDate(command.seasonYear, command.epochDay)?.let {
            return failure(it)
        }
        val member = state.members[command.staffId]
            ?: return failure(StaffError.StaffNotFound(command.staffId))
        if (member.clubId != command.clubId) {
            return failure(StaffError.StaffNotInClub(command.staffId, command.clubId))
        }
        val severance = severanceEur(member, command.epochDay)
        val effect = ledgerEffect(
            state = state,
            kind = StaffLedgerEffectKind.SEVERANCE,
            member = member,
            epochDay = command.epochDay,
            amountEur = -severance,
            detail = "Indenização por demissão de ${member.name} (${member.role})",
        )
        val newState = state.copy(
            members = state.members - member.id,
            nextEffectSequence = state.nextEffectSequence + 1L,
            clubMemory = memoryAfterChange(state, command.clubId, member.role, command.epochDay),
        )
        return StaffCommandResult.Success(
            newState, listOf(effect), member, severanceEur = severance,
        )
    }

    /**
     * Renova por [RenewStaffCommand.extraSeasons] temporadas a mais sobre
     * o fim atual (nunca encurta), com novo salário que não pode cair
     * abaixo do atual nem do piso de mercado. A margem só precisa cobrir
     * o aumento semanal; o orçamento cobre o bônus de renovação
     * ([RENEWAL_BONUS_WEEKS] semanas do novo salário). Contrato já
     * vencido não renova: é contratação nova pelo mercado.
     */
    fun renew(state: StaffState, command: RenewStaffCommand): StaffCommandResult {
        if (command.budget.clubId != command.clubId) {
            return failure(
                StaffError.BudgetClubMismatch(command.clubId, command.budget.clubId),
            )
        }
        validateSeasonAndDate(command.seasonYear, command.epochDay)?.let {
            return failure(it)
        }
        if (command.extraSeasons !in MIN_CONTRACT_SEASONS..MAX_CONTRACT_SEASONS) {
            return failure(StaffError.InvalidContractSeasons(command.extraSeasons))
        }
        val member = state.members[command.staffId]
            ?: return failure(StaffError.StaffNotFound(command.staffId))
        if (member.clubId != command.clubId) {
            return failure(StaffError.StaffNotInClub(command.staffId, command.clubId))
        }
        if (member.isExpiredIn(command.seasonYear)) {
            return failure(
                StaffError.ContractAlreadyExpired(
                    member.id, member.contractUntilSeasonYear, command.seasonYear,
                ),
            )
        }
        if (command.newWeeklyWageEur <= 0L) {
            return failure(StaffError.InvalidWage(command.newWeeklyWageEur))
        }
        if (command.newWeeklyWageEur < member.weeklyWageEur) {
            return failure(
                StaffError.WageDecreaseNotAllowed(
                    member.weeklyWageEur, command.newWeeklyWageEur,
                ),
            )
        }
        val minimumWage = minimumWeeklyWageEur(
            member.role, member.quality, member.specialty,
            member.scoutLevel, member.regionCode,
        )
        if (command.newWeeklyWageEur < minimumWage) {
            return failure(
                StaffError.WageBelowMarket(command.newWeeklyWageEur, minimumWage),
            )
        }
        val wageIncrease = command.newWeeklyWageEur - member.weeklyWageEur
        if (wageIncrease > command.budget.wageMarginWeeklyEur) {
            return failure(
                StaffError.InsufficientWageMargin(
                    wageIncrease, command.budget.wageMarginWeeklyEur,
                ),
            )
        }
        val bonus = command.newWeeklyWageEur * RENEWAL_BONUS_WEEKS
        if (bonus > command.budget.availableBudgetEur) {
            return failure(
                StaffError.InsufficientBudget(bonus, command.budget.availableBudgetEur),
            )
        }
        val renewed = member.copy(
            weeklyWageEur = command.newWeeklyWageEur,
            contractUntilSeasonYear = member.contractUntilSeasonYear + command.extraSeasons,
        )
        val effect = ledgerEffect(
            state = state,
            kind = StaffLedgerEffectKind.RENEWAL_BONUS,
            member = renewed,
            epochDay = command.epochDay,
            amountEur = -bonus,
            detail = "Bônus de renovação de ${member.name} (${member.role})",
        )
        val newState = state.copy(
            members = state.members + (renewed.id to renewed),
            nextEffectSequence = state.nextEffectSequence + 1L,
            clubMemory = memoryAfterChange(state, command.clubId, member.role, command.epochDay),
        )
        return StaffCommandResult.Success(newState, listOf(effect), renewed)
    }

    private fun validateCandidate(candidate: StaffCandidate): StaffError? {
        if (candidate.name.isBlank()) return StaffError.InvalidName(candidate.name)
        if (candidate.quality !in 1..100) {
            return StaffError.InvalidQuality(candidate.quality)
        }
        if (candidate.specialty !in candidate.role.specialties) {
            return StaffError.InvalidSpecialty(candidate.role, candidate.specialty)
        }
        if (candidate.weeklyWageEur <= 0L) {
            return StaffError.InvalidWage(candidate.weeklyWageEur)
        }
        if (candidate.signingBonusEur != null && candidate.signingBonusEur < 0L) {
            return StaffError.InvalidSigningBonus(candidate.signingBonusEur)
        }
        if (candidate.role.isScout) {
            val level = candidate.scoutLevel
            if (level == null || level !in 1..5) {
                return StaffError.InvalidScoutLevel(level)
            }
            if (!ScoutQualityBands.isQualityInBand(level, candidate.quality)) {
                return StaffError.ScoutQualityOutOfBand(level, candidate.quality)
            }
            val region = candidate.regionCode?.let { normalizeRegion(it) }
            if (region == null || !isValidRegion(region)) {
                return StaffError.InvalidRegion(candidate.regionCode)
            }
            if (candidate.specialty.toScoutSpecialty() == null) {
                return StaffError.InvalidSpecialty(candidate.role, candidate.specialty)
            }
        } else if (candidate.scoutLevel != null || candidate.regionCode != null) {
            return StaffError.UnexpectedScoutFields(candidate.role)
        }
        return null
    }

    private fun validateSeasonAndDate(seasonYear: Int, epochDay: Long): StaffError? {
        if (seasonYear !in 2000..2100) {
            return StaffError.InvalidDate("Temporada inválida: $seasonYear.")
        }
        if (epochDay < 0L) return StaffError.InvalidDate("Data inválida: epochDay $epochDay.")
        return null
    }

    private fun ledgerEffect(
        state: StaffState,
        kind: StaffLedgerEffectKind,
        member: StaffMember,
        epochDay: Long,
        amountEur: Long,
        detail: String,
    ): StaffLedgerEffect = StaffLedgerEffect(
        kind = kind,
        clubId = member.clubId,
        staffId = member.id,
        role = member.role,
        epochDay = epochDay,
        amountEur = amountEur,
        suggestedKey = "staff-${kind.name.lowercase()}:${member.clubId.value}:" +
            "${member.id}:${state.nextEffectSequence}",
        detail = detail,
    )

    private fun memoryAfterChange(
        state: StaffState,
        clubId: ClubId,
        role: StaffRole,
        epochDay: Long,
    ): Map<ClubId, StaffClubMemory> {
        val memory = state.clubMemory[clubId] ?: StaffClubMemory(clubId)
        return state.clubMemory + (clubId to memory.copy(
            lastChangeEpochDayByRole = memory.lastChangeEpochDayByRole + (role to epochDay),
        ))
    }

    private fun failure(error: StaffError): StaffCommandResult =
        StaffCommandResult.Failure(error)

    // ------------------------------------------------------------------
    // Custo semanal e espelhos para os sistemas existentes
    // ------------------------------------------------------------------

    /**
     * Cache de uma entrada da folha de staff de todos os clubes, por
     * identidade do mapa de membros (mesma convenção/ressalva do cache
     * de folha de jogadores em FinanceEngine). Sem ele, cada leitura de
     * margem/saúde varria os ~1,3 mil membros da comissão.
     */
    private var cachedMembersMap: Map<String, StaffMember>? = null
    private var cachedMembersSize: Int = -1
    private var cachedWeeklyCosts: Map<ClubId, Long> = emptyMap()

    /** Folha semanal total da comissão do clube, em euros. */
    fun weeklyCostEur(state: StaffState, clubId: ClubId): Long {
        val members = state.members
        synchronized(this) {
            if (cachedMembersMap === members && cachedMembersSize == members.size) {
                return cachedWeeklyCosts[clubId] ?: 0L
            }
            val costs = HashMap<ClubId, Long>()
            for (member in members.values) {
                costs[member.clubId] = (costs[member.clubId] ?: 0L) +
                    member.weeklyWageEur
            }
            cachedMembersMap = members
            cachedMembersSize = members.size
            cachedWeeklyCosts = costs
            return costs[clubId] ?: 0L
        }
    }

    /** Folha semanal por papel (todos os papéis, zero onde não há ninguém). */
    fun weeklyCostByRoleEur(state: StaffState, clubId: ClubId): Map<StaffRole, Long> {
        val byRole = state.membersOf(clubId).groupBy { it.role }
        return StaffRole.values().associateWith { role ->
            byRole[role]?.sumOf { it.weeklyWageEur } ?: 0L
        }
    }

    /**
     * Lançamento da folha semanal do clube para a segunda-feira
     * [mondayEpochDay]; `null` se a folha é zero. A chave é idempotente
     * por clube/semana: reprocessar a semana não cobra duas vezes.
     */
    fun weeklyWageLedgerEffect(
        state: StaffState,
        clubId: ClubId,
        mondayEpochDay: Long,
    ): StaffLedgerEffect? {
        val cost = weeklyCostEur(state, clubId)
        if (cost <= 0L) return null
        return StaffLedgerEffect(
            kind = StaffLedgerEffectKind.WEEKLY_WAGES,
            clubId = clubId,
            staffId = null,
            role = null,
            epochDay = mondayEpochDay,
            amountEur = -cost,
            suggestedKey = "staff-wages:${clubId.value}:$mondayEpochDay",
            detail = "Folha semanal da comissão técnica",
        )
    }

    /**
     * Qualidades para sincronizar em [ClubDevelopmentState]: auxiliar,
     * diretor de base (treinador de base) e preparador físico. Vaga
     * aberta sincroniza [VACANT_QUALITY] — demitir e não repor cobra nos
     * motores existentes, não é neutro.
     */
    fun developmentQualities(state: StaffState, clubId: ClubId): StaffDevelopmentQualities =
        StaffDevelopmentQualities(
            assistantQuality = effectiveQuality(state, clubId, StaffRole.ASSISTANT),
            youthCoachQuality = effectiveQuality(state, clubId, StaffRole.ACADEMY_DIRECTOR),
            fitnessCoachQuality = effectiveQuality(state, clubId, StaffRole.FITNESS_COACH),
        )

    /** Olheiros do clube espelhados para `ScoutingState`, sem perda. */
    fun scoutStatesOf(state: StaffState, clubId: ClubId): List<ScoutState> =
        state.scoutsOf(clubId).mapNotNull { it.toScoutState() }

    /** Qualidade do titular do papel, ou [VACANT_QUALITY] se a vaga está aberta. */
    fun effectiveQuality(state: StaffState, clubId: ClubId, role: StaffRole): Int =
        state.memberInRole(clubId, role)?.quality ?: VACANT_QUALITY

    // ------------------------------------------------------------------
    // Efeitos quantificados (funções puras, milésimos: 1000 = neutro)
    // ------------------------------------------------------------------

    /**
     * Todos os efeitos da comissão de um clube, prontos para o
     * coordenador ligar nos motores existentes. Qualidade 60 é o neutro
     * (1000) em todos os canais, vaga aberta usa [VACANT_QUALITY] e
     * especialidade soma +50 milésimos no seu canal (+20 em todos os
     * canais do papel para `GENERAL`).
     *
     * Canais em que "maior é melhor": plano/familiaridade/coesão do
     * auxiliar, tolerância a carga e recuperação diária do preparador,
     * velocidade de recuperação do médico, desenvolvimento de goleiros,
     * desenvolvimento/realização/fornada da base. Canais em que "menor
     * é melhor": [fitnessFatigueDeltaMilli] (fadiga gerada pela carga),
     * [fitnessTrainingInjuryRiskMilli] (risco de lesão de treino) e
     * [medicalInjuryDaysMilli] (duração inicial da lesão).
     */
    data class StaffEffects(
        val assistantQuality: Int,
        val fitnessCoachQuality: Int,
        val medicalQuality: Int,
        val goalkeeperCoachQuality: Int,
        val academyDirectorQuality: Int,
        val scoutCount: Int,
        val bestScoutLevel: Int,
        /** Qualidade do plano semanal do auxiliar (desenvolvimento/focos). */
        val assistantPlanQualityMilli: Int,
        /** Ganho de familiaridade tática por semana de treino no preset. */
        val assistantFamiliarityGainMilli: Int,
        /** Ganho de coesão/entrosamento do clube. */
        val assistantCohesionGainMilli: Int,
        /** Carga que o elenco tolera antes de a razão aguda/crônica cobrar. */
        val fitnessLoadToleranceMilli: Int,
        /** Fadiga gerada por ponto de carga (menor é melhor). */
        val fitnessFatigueDeltaMilli: Int,
        /** Recuperação extra de fadiga por dia, em milésimos de ponto. */
        val fitnessDailyRecoveryBonusMilli: Int,
        /** Risco de lesão de treino (menor é melhor). */
        val fitnessTrainingInjuryRiskMilli: Int,
        /** Velocidade de recuperação de lesão (dias restantes caem mais rápido). */
        val medicalRecoverySpeedMilli: Int,
        /** Duração inicial da lesão ao acontecer (menor é melhor). */
        val medicalInjuryDaysMilli: Int,
        /** Bônus de fitness no retorno de lesão, em pontos (pode ser negativo). */
        val medicalReturnFitnessBonus: Int,
        /** Desenvolvimento geral dos goleiros. */
        val goalkeeperDevelopmentMilli: Int,
        /** Desenvolvimento de reflexo/defesa de chute dos goleiros. */
        val goalkeeperShotStoppingMilli: Int,
        /** Desenvolvimento de distribuição com os pés dos goleiros. */
        val goalkeeperDistributionMilli: Int,
        /** Desenvolvimento semanal dos jovens da base. */
        val academyYouthDevelopmentMilli: Int,
        /** Fração do potencial que o jovem realiza ao longo da formação. */
        val academyPotentialRealizationMilli: Int,
        /** Deslocamento da média de potencial da fornada, em milésimos de ponto. */
        val academyIntakePotentialDeltaMilli: Int,
        /** Capacidade diária total de observação do departamento de scout. */
        val scoutDailyObservationCapacity: Int,
    )

    private fun factorMilli(quality: Int, perPointMilli: Int): Int =
        (1000 + (quality.coerceIn(1, 100) - NEUTRAL_QUALITY) * perPointMilli)
            .coerceIn(700, 1350)

    private fun specialtyBonusMilli(
        member: StaffMember?,
        channelSpecialty: StaffSpecialty,
    ): Int = when {
        member == null -> 0
        member.specialty == channelSpecialty -> 50
        member.specialty == StaffSpecialty.GENERAL -> 20
        else -> 0
    }

    // Auxiliar: qualidade 90 -> plano 1,18x, familiaridade 1,21x, coesão 1,15x.
    fun assistantPlanQualityMilli(quality: Int): Int = factorMilli(quality, 6)
    fun assistantFamiliarityGainMilli(quality: Int): Int = factorMilli(quality, 7)
    fun assistantCohesionGainMilli(quality: Int): Int = factorMilli(quality, 5)

    // Preparador: qualidade 90 -> tolerância 1,12x, fadiga 0,88x,
    // +0,9 ponto/dia de recuperação, risco de lesão de treino 0,82x.
    fun fitnessLoadToleranceMilli(quality: Int): Int = factorMilli(quality, 4)
    fun fitnessFatigueDeltaMilli(quality: Int): Int = factorMilli(quality, -4)
    fun fitnessDailyRecoveryBonusMilli(quality: Int): Int =
        (quality.coerceIn(1, 100) - NEUTRAL_QUALITY) * 30
    fun fitnessTrainingInjuryRiskMilli(quality: Int): Int = factorMilli(quality, -6)

    // Médico: qualidade 90 -> recuperação 1,18x, lesão inicial 0,88x,
    // retorno com +6 de fitness. Qualidade 35 (vaga) inverte os sinais.
    fun medicalRecoverySpeedMilli(quality: Int): Int = factorMilli(quality, 6)
    fun medicalInjuryDaysMilli(quality: Int): Int = factorMilli(quality, -4)
    fun medicalReturnFitnessBonus(quality: Int): Int =
        ((quality.coerceIn(1, 100) - NEUTRAL_QUALITY) / 5.0).roundToInt()

    // Goleiros: qualidade 90 -> desenvolvimento 1,21x.
    fun goalkeeperDevelopmentMilli(quality: Int): Int = factorMilli(quality, 7)

    // Base: qualidade 90 -> desenvolvimento do jovem 1,18x, realização
    // de potencial 1,15x, média de potencial da fornada +1,8 ponto.
    fun academyYouthDevelopmentMilli(quality: Int): Int = factorMilli(quality, 6)
    fun academyPotentialRealizationMilli(quality: Int): Int = factorMilli(quality, 5)
    fun academyIntakePotentialDeltaMilli(quality: Int): Int =
        (quality.coerceIn(1, 100) - NEUTRAL_QUALITY) * 60

    /**
     * Aplica um multiplicador de desenvolvimento a um progresso em
     * milésimos, com sinal: evolução positiva cresce com comissão
     * melhor; declínio de veterano (negativo) encolhe. É o formato de
     * `TrainingEngine.developmentMilli`.
     */
    fun adjustedDevelopmentMilli(baseMilli: Int, multiplierMilli: Int): Int {
        require(multiplierMilli > 0) { "adjustedDevelopmentMilli: multiplicador inválido" }
        return if (baseMilli >= 0) {
            baseMilli * multiplierMilli / 1000
        } else {
            baseMilli * 1000 / multiplierMilli
        }
    }

    /** Dias de lesão ao acontecer, já com o departamento médico do clube. */
    fun adjustedInjuryDays(baseDays: Int, medicalQuality: Int): Int {
        if (baseDays <= 0) return 0
        return max(1, ceil(baseDays * medicalInjuryDaysMilli(medicalQuality) / 1000.0).toInt())
    }

    /**
     * Dias restantes depois de [elapsedDays] de tratamento: a velocidade
     * de recuperação faz o relógio da lesão andar mais rápido (ou mais
     * devagar com departamento fraco/vaga aberta).
     */
    fun injuryDaysRemainingAfter(
        initialDays: Int,
        elapsedDays: Int,
        medicalQuality: Int,
    ): Int {
        if (initialDays <= 0) return 0
        val treatedMilliDays = elapsedDays.coerceAtLeast(0).toLong() *
            medicalRecoverySpeedMilli(medicalQuality)
        val remainingMilliDays = initialDays.toLong() * 1000L - treatedMilliDays
        if (remainingMilliDays <= 0L) return 0
        return ceil(remainingMilliDays / 1000.0).toInt()
    }

    /** Risco semanal de lesão de treino (milésimos) com o preparador do clube. */
    fun adjustedTrainingInjuryRiskMilli(baseRiskMilli: Int, fitnessQuality: Int): Int =
        max(0, baseRiskMilli * fitnessTrainingInjuryRiskMilli(fitnessQuality) / 1000)

    // Olheiro: mesmos números do scout existente (ganho diário de
    // conhecimento por nível, capacidade de observação e alvos por
    // missão), para UI/prévia sem precisar abrir o ScoutingEngine. Quem
    // processa observação continua sendo o scout, pelo espelho.
    private val SCOUT_DAILY_KNOWLEDGE_GAIN = intArrayOf(16, 24, 34, 46, 60)

    /**
     * Ganho bruto de conhecimento por dia de observação do olheiro,
     * antes do retorno decrescente do conhecimento acumulado.
     * Especialidade que casa com o alvo vale 1,5x, a que não casa 0,8x,
     * geral 1,0x e encaixe tático 1,25x; região própria 1,25x, mundial
     * 1,0x, estranha 0,8x — as mesmas regras do scout existente.
     */
    fun scoutDailyKnowledgeGain(
        scoutLevel: Int,
        specialty: ScoutSpecialty,
        specialtyMatchesTarget: Boolean,
        regionMatchesMission: Boolean,
        scoutRegionIsWorld: Boolean,
    ): Int {
        require(scoutLevel in 1..5) { "scoutDailyKnowledgeGain: nível fora de 1..5" }
        val specialtyMilli = when {
            specialty == ScoutSpecialty.TACTICAL_FIT -> 1250
            specialty == ScoutSpecialty.GENERAL -> 1000
            specialtyMatchesTarget -> 1500
            else -> 800
        }
        val regionMilli = when {
            regionMatchesMission && !scoutRegionIsWorld -> 1250
            scoutRegionIsWorld -> 1000
            regionMatchesMission -> 1000
            else -> 800
        }
        return SCOUT_DAILY_KNOWLEDGE_GAIN[scoutLevel - 1] * specialtyMilli / 1000 *
            regionMilli / 1000
    }

    /** Jogadores que o olheiro observa por dia de missão (2 + nível). */
    fun scoutDailyObservationCapacity(scoutLevel: Int): Int {
        require(scoutLevel in 1..5) { "scoutDailyObservationCapacity: nível fora de 1..5" }
        return 2 + scoutLevel
    }

    /**
     * Dias de observação diária para o conhecimento sair de 0 até
     * [targetKnowledgeMilli] (0..1000), com o retorno decrescente do
     * modelo atual. É a leitura de velocidade/precisão do olheiro:
     * nível maior chega antes na faixa estreita.
     */
    fun scoutDaysToKnowledge(
        scoutLevel: Int,
        targetKnowledgeMilli: Int = 700,
        specialty: ScoutSpecialty = ScoutSpecialty.GENERAL,
        specialtyMatchesTarget: Boolean = false,
        regionMatchesMission: Boolean = true,
        scoutRegionIsWorld: Boolean = false,
    ): Int {
        require(targetKnowledgeMilli in 1..1000) {
            "scoutDaysToKnowledge: alvo fora de 1..1000"
        }
        val rawGain = scoutDailyKnowledgeGain(
            scoutLevel, specialty, specialtyMatchesTarget,
            regionMatchesMission, scoutRegionIsWorld,
        )
        var knowledge = 0
        var days = 0
        while (knowledge < targetKnowledgeMilli && days < 3650) {
            val gain = max(1, rawGain * (1000 - knowledge) / 1000)
            knowledge = min(1000, knowledge + gain)
            days++
        }
        return days
    }

    /** Efeitos completos da comissão do clube, com bônus de especialidade. */
    fun effectsFor(state: StaffState, clubId: ClubId): StaffEffects {
        val assistant = state.memberInRole(clubId, StaffRole.ASSISTANT)
        val fitness = state.memberInRole(clubId, StaffRole.FITNESS_COACH)
        val medical = state.memberInRole(clubId, StaffRole.MEDICAL)
        val goalkeeper = state.memberInRole(clubId, StaffRole.GOALKEEPER_COACH)
        val academy = state.memberInRole(clubId, StaffRole.ACADEMY_DIRECTOR)
        val scouts = state.scoutsOf(clubId)
        val assistantQuality = assistant?.quality ?: VACANT_QUALITY
        val fitnessQuality = fitness?.quality ?: VACANT_QUALITY
        val medicalQuality = medical?.quality ?: VACANT_QUALITY
        val goalkeeperQuality = goalkeeper?.quality ?: VACANT_QUALITY
        val academyQuality = academy?.quality ?: VACANT_QUALITY
        return StaffEffects(
            assistantQuality = assistantQuality,
            fitnessCoachQuality = fitnessQuality,
            medicalQuality = medicalQuality,
            goalkeeperCoachQuality = goalkeeperQuality,
            academyDirectorQuality = academyQuality,
            scoutCount = scouts.size,
            bestScoutLevel = scouts.maxOfOrNull { it.scoutLevel ?: 0 } ?: 0,
            assistantPlanQualityMilli = assistantPlanQualityMilli(assistantQuality) +
                specialtyBonusMilli(assistant, StaffSpecialty.TACTICAL),
            assistantFamiliarityGainMilli = assistantFamiliarityGainMilli(assistantQuality) +
                specialtyBonusMilli(assistant, StaffSpecialty.TACTICAL),
            assistantCohesionGainMilli = assistantCohesionGainMilli(assistantQuality) +
                specialtyBonusMilli(assistant, StaffSpecialty.MAN_MANAGEMENT),
            fitnessLoadToleranceMilli = fitnessLoadToleranceMilli(fitnessQuality) +
                specialtyBonusMilli(fitness, StaffSpecialty.CONDITIONING),
            fitnessFatigueDeltaMilli = fitnessFatigueDeltaMilli(fitnessQuality) -
                specialtyBonusMilli(fitness, StaffSpecialty.CONDITIONING),
            fitnessDailyRecoveryBonusMilli = fitnessDailyRecoveryBonusMilli(fitnessQuality) +
                specialtyBonusMilli(fitness, StaffSpecialty.CONDITIONING) * 10,
            fitnessTrainingInjuryRiskMilli = fitnessTrainingInjuryRiskMilli(fitnessQuality) -
                specialtyBonusMilli(fitness, StaffSpecialty.INJURY_PREVENTION),
            medicalRecoverySpeedMilli = medicalRecoverySpeedMilli(medicalQuality) +
                specialtyBonusMilli(medical, StaffSpecialty.REHABILITATION),
            medicalInjuryDaysMilli = medicalInjuryDaysMilli(medicalQuality) -
                specialtyBonusMilli(medical, StaffSpecialty.PHYSIOTHERAPY),
            medicalReturnFitnessBonus = medicalReturnFitnessBonus(medicalQuality) +
                when (medical?.specialty) {
                    StaffSpecialty.SPORTS_MEDICINE -> 2
                    StaffSpecialty.GENERAL -> 1
                    else -> 0
                },
            goalkeeperDevelopmentMilli = goalkeeperDevelopmentMilli(goalkeeperQuality) +
                if (goalkeeper?.specialty == StaffSpecialty.GENERAL) 20 else 0,
            goalkeeperShotStoppingMilli = goalkeeperDevelopmentMilli(goalkeeperQuality) +
                specialtyBonusMilli(goalkeeper, StaffSpecialty.SHOT_STOPPING),
            goalkeeperDistributionMilli = goalkeeperDevelopmentMilli(goalkeeperQuality) +
                specialtyBonusMilli(goalkeeper, StaffSpecialty.DISTRIBUTION),
            academyYouthDevelopmentMilli = academyYouthDevelopmentMilli(academyQuality) +
                specialtyBonusMilli(academy, StaffSpecialty.YOUTH_DEVELOPMENT),
            academyPotentialRealizationMilli = academyPotentialRealizationMilli(academyQuality) +
                specialtyBonusMilli(academy, StaffSpecialty.PLAYER_PATHWAY),
            academyIntakePotentialDeltaMilli = academyIntakePotentialDeltaMilli(academyQuality) +
                specialtyBonusMilli(academy, StaffSpecialty.TALENT_IDENTIFICATION) * 10,
            scoutDailyObservationCapacity = scouts.sumOf {
                scoutDailyObservationCapacity(it.scoutLevel ?: 1)
            },
        )
    }

    // ------------------------------------------------------------------
    // Expiração de contrato por temporada
    // ------------------------------------------------------------------

    /** Evento estruturado de contrato de staff vencido no rollover. */
    data class StaffContractExpiredEvent(
        val staffId: String,
        val clubId: ClubId,
        val role: StaffRole,
        val name: String,
        val quality: Int,
        val weeklyWageEur: Long,
        val contractUntilSeasonYear: Int,
        /** Temporada em que a expiração foi processada. */
        val expiredInSeasonYear: Int,
        val epochDay: Long,
    )

    data class StaffExpiryResult(
        val state: StaffState,
        val events: List<StaffContractExpiredEvent>,
        /** Folha semanal que saiu do clube com os vencidos. */
        val weeklyCostRemovedEur: Long,
    )

    /** Membros cujo contrato termina nesta temporada (alerta de renovação). */
    fun contractsExpiringIn(state: StaffState, seasonYear: Int): List<StaffMember> =
        state.members.values
            .filter { it.contractUntilSeasonYear == seasonYear }
            .sortedWith(compareBy({ it.clubId.value }, { it.role.ordinal }, { it.id }))

    /**
     * Remove quem tem contrato vencido antes de [seasonYear] e devolve
     * um evento por saída, em ordem estável. Idempotente: chamar de novo
     * na mesma temporada não emite evento repetido, porque o membro já
     * saiu. Sem indenização — contrato cumprido até o fim.
     */
    fun expireContracts(
        state: StaffState,
        seasonYear: Int,
        epochDay: Long,
    ): StaffExpiryResult {
        require(seasonYear in 2000..2100) { "expireContracts: seasonYear inválido" }
        require(epochDay >= 0L) { "expireContracts: epochDay negativo" }
        val expired = state.members.values
            .filter { it.isExpiredIn(seasonYear) }
            .sortedWith(compareBy({ it.clubId.value }, { it.role.ordinal }, { it.id }))
        if (expired.isEmpty()) return StaffExpiryResult(state, emptyList(), 0L)
        val events = expired.map { member ->
            StaffContractExpiredEvent(
                staffId = member.id,
                clubId = member.clubId,
                role = member.role,
                name = member.name,
                quality = member.quality,
                weeklyWageEur = member.weeklyWageEur,
                contractUntilSeasonYear = member.contractUntilSeasonYear,
                expiredInSeasonYear = seasonYear,
                epochDay = epochDay,
            )
        }
        return StaffExpiryResult(
            state = state.copy(members = state.members - expired.map { it.id }.toSet()),
            events = events,
            weeklyCostRemovedEur = expired.sumOf { it.weeklyWageEur },
        )
    }

    // ------------------------------------------------------------------
    // Plano de contratação da CPU
    // ------------------------------------------------------------------

    data class CpuStaffContext(
        val clubId: ClubId,
        val reputation: Int,
        val seasonYear: Int,
        val epochDay: Long,
        /** Seed do mundo/carreira: o mercado que a CPU enxerga é o mesmo do jogador. */
        val seed: Long,
        val budget: StaffBudgetInput,
        val regionCode: String = "WORLD",
    ) {
        init {
            require(reputation in 1..100) { "CpuStaffContext.reputation fora de 1..100" }
            require(seasonYear in 2000..2100) { "CpuStaffContext.seasonYear inválido" }
            require(epochDay >= 0L) { "CpuStaffContext.epochDay negativo" }
            require(budget.clubId == clubId) { "CpuStaffContext.budget de outro clube" }
            require(regionCode.isNotBlank()) { "CpuStaffContext.regionCode vazio" }
        }
    }

    /** Uma ação do plano da CPU, executável pelos comandos validados. */
    sealed interface CpuStaffAction {
        val reason: String

        data class Hire(
            val candidate: StaffCandidate,
            val contractSeasons: Int,
            override val reason: String,
        ) : CpuStaffAction

        data class Fire(
            val staffId: String,
            val severanceEur: Long,
            override val reason: String,
        ) : CpuStaffAction

        data class Renew(
            val staffId: String,
            val extraSeasons: Int,
            val newWeeklyWageEur: Long,
            override val reason: String,
        ) : CpuStaffAction
    }

    data class CpuStaffPlan(
        val clubId: ClubId,
        val seasonYear: Int,
        val epochDay: Long,
        val actions: List<CpuStaffAction> = emptyList(),
        /** Gasto imediato projetado: luvas + indenizações + bônus. */
        val projectedBudgetSpendEur: Long = 0L,
        /** Folha semanal projetada depois do plano. */
        val projectedWeeklyCostEur: Long = 0L,
        /** Por que o plano é este (inclusive quando é vazio). */
        val summary: String = "",
        /** Próxima revisão permitida pelo cooldown. */
        val nextReviewEpochDay: Long = 0L,
    )

    /**
     * Decide o que a CPU faz com a comissão do clube nesta revisão, sem
     * mutar nada. Prioridades, nesta ordem:
     *
     * 1. preencher vaga aberta dos papéis únicos e completar o
     *    departamento de scout até o tamanho da reputação (até 2
     *    contratações por revisão);
     * 2. renovar quem está na última temporada e ainda está no nível do
     *    clube;
     * 3. substituir o papel mais fraco em relação ao alvo da reputação,
     *    só com ganho de qualidade de pelo menos [CPU_UPGRADE_MIN_GAIN],
     *    titular com tempo de casa, fora do cooldown de troca e dentro
     *    do teto de substituições da temporada.
     *
     * Toda contratação sai do mesmo [candidateMarket] do jogador e cabe
     * no orçamento/margem informados, já descontando o que as ações
     * anteriores do plano gastam e liberando o salário de quem sai numa
     * substituição. Dentro do cooldown de revisão e sem vaga aberta, o
     * plano é vazio — a CPU não troca staff toda semana.
     */
    fun planCpuStaff(state: StaffState, context: CpuStaffContext): CpuStaffPlan {
        val clubId = context.clubId
        val memory = state.clubMemory[clubId]
        val members = state.membersOf(clubId)
        val vacantRoles = StaffRole.values()
            .filter { !it.isScout && members.none { member -> member.role == it } }
        val scoutShortage = targetScoutCount(context.reputation) -
            members.count { it.role.isScout }
        val hasVacancy = vacantRoles.isNotEmpty() || scoutShortage > 0
        val lastReview = memory?.lastCpuReviewEpochDay ?: -1L
        if (lastReview >= 0L && context.epochDay - lastReview < CPU_REVIEW_COOLDOWN_DAYS &&
            !hasVacancy
        ) {
            return CpuStaffPlan(
                clubId = clubId,
                seasonYear = context.seasonYear,
                epochDay = context.epochDay,
                projectedWeeklyCostEur = weeklyCostEur(state, clubId),
                summary = "Cooldown de revisão da CPU até o epochDay " +
                    "${lastReview + CPU_REVIEW_COOLDOWN_DAYS}.",
                nextReviewEpochDay = lastReview + CPU_REVIEW_COOLDOWN_DAYS,
            )
        }

        val targetQuality = targetQualityForReputation(context.reputation)
        var budgetLeft = context.budget.availableBudgetEur
        var marginLeft = context.budget.wageMarginWeeklyEur
        var projectedWeeklyCost = weeklyCostEur(state, clubId)
        var projectedSpend = 0L
        val actions = mutableListOf<CpuStaffAction>()
        val employedIds = state.members.keys

        fun bestAffordableCandidate(
            role: StaffRole,
            minimumQuality: Int,
            extraMarginWeeklyEur: Long = 0L,
            extraBudgetEur: Long = 0L,
        ): StaffCandidate? {
            // A CPU mira o nível do clube, não o topo do mercado: com
            // margem folgada ela não compra estrela de comissão para
            // clube médio. Acima do teto só entra o mais barato deles,
            // quando ninguém na faixa cabe.
            val qualityCeiling = targetQuality + 8
            val affordable = candidateMarket(
                seed = context.seed,
                clubId = clubId,
                role = role,
                seasonYear = context.seasonYear,
                reputation = context.reputation,
                regionCode = context.regionCode,
            ).filter { candidate ->
                candidate.candidateId !in employedIds &&
                    candidate.quality >= minimumQuality &&
                    candidate.weeklyWageEur <= marginLeft + extraMarginWeeklyEur &&
                    candidate.effectiveSigningBonusEur <= budgetLeft + extraBudgetEur
            }
            return affordable.firstOrNull { it.quality <= qualityCeiling }
                ?: affordable.lastOrNull()
        }

        fun addHire(candidate: StaffCandidate, reason: String) {
            val seasons = if (candidate.quality >= targetQuality) 3 else 2
            actions += CpuStaffAction.Hire(candidate, seasons, reason)
            budgetLeft -= candidate.effectiveSigningBonusEur
            marginLeft -= candidate.weeklyWageEur
            projectedSpend += candidate.effectiveSigningBonusEur
            projectedWeeklyCost += candidate.weeklyWageEur
        }

        // 1) Vagas abertas primeiro: comissão incompleta cobra todo dia.
        for (role in vacantRoles) {
            if (actions.size >= 2) break
            val candidate = bestAffordableCandidate(role, targetQuality - 8)
                ?: bestAffordableCandidate(role, 20)
                ?: continue
            addHire(candidate, "Preencher vaga aberta de $role.")
        }
        if (actions.isEmpty() && scoutShortage > 0) {
            val candidate = bestAffordableCandidate(
                StaffRole.SCOUT,
                ScoutQualityBands.minQuality(
                    when {
                        context.reputation >= 85 -> 4
                        context.reputation >= 70 -> 3
                        context.reputation >= 55 -> 2
                        else -> 1
                    },
                ),
            ) ?: bestAffordableCandidate(StaffRole.SCOUT, 20)
            if (candidate != null) {
                addHire(candidate, "Completar o quadro de olheiros da reputação.")
            }
        }

        // 2) Renovação de quem vence nesta temporada e segue no nível.
        if (actions.isEmpty()) {
            val expiring = members
                .filter {
                    it.contractUntilSeasonYear <= context.seasonYear &&
                        it.quality >= targetQuality - 10
                }
                .sortedWith(
                    compareByDescending<StaffMember> { it.quality }.thenBy { it.id },
                )
                .firstOrNull()
            if (expiring != null) {
                val newWage = suggestedRenewalWeeklyWageEur(expiring)
                val increase = newWage - expiring.weeklyWageEur
                val bonus = newWage * RENEWAL_BONUS_WEEKS
                if (increase <= marginLeft && bonus <= budgetLeft) {
                    actions += CpuStaffAction.Renew(
                        staffId = expiring.id,
                        extraSeasons = 2,
                        newWeeklyWageEur = newWage,
                        reason = "Renovar ${expiring.role} na última temporada " +
                            "do contrato.",
                    )
                    budgetLeft -= bonus
                    marginLeft -= increase
                    projectedSpend += bonus
                    projectedWeeklyCost += increase
                }
            }
        }

        // 3) Substituição do papel mais fraco, com todas as travas anti-churn.
        if (actions.isEmpty()) {
            val changesThisSeason = if (memory?.cpuChangesSeasonYear == context.seasonYear) {
                memory.cpuChangesInSeason
            } else {
                0
            }
            val lastChange = memory?.lastCpuChangeEpochDay ?: -1L
            val changeAllowed = changesThisSeason < CPU_MAX_CHANGES_PER_SEASON &&
                (lastChange < 0L ||
                    context.epochDay - lastChange >= CPU_CHANGE_COOLDOWN_DAYS)
            if (changeAllowed) {
                val weakest = members
                    .filter { !it.role.isScout }
                    .filter { it.quality < targetQuality - 5 }
                    .filter {
                        it.hiredEpochDay < 0L ||
                            context.epochDay - it.hiredEpochDay >= CPU_MIN_TENURE_DAYS
                    }
                    .sortedWith(
                        compareBy<StaffMember> { it.quality }.thenBy { it.id },
                    )
                    .firstOrNull()
                if (weakest != null) {
                    val severance = severanceEur(weakest, context.epochDay)
                    val candidate = bestAffordableCandidate(
                        role = weakest.role,
                        minimumQuality = weakest.quality + CPU_UPGRADE_MIN_GAIN,
                        extraMarginWeeklyEur = weakest.weeklyWageEur,
                        extraBudgetEur = -severance,
                    )
                    if (candidate != null && severance <= budgetLeft) {
                        actions += CpuStaffAction.Fire(
                            staffId = weakest.id,
                            severanceEur = severance,
                            reason = "Substituir ${weakest.role} abaixo do nível " +
                                "do clube (qualidade ${weakest.quality}, alvo " +
                                "$targetQuality).",
                        )
                        budgetLeft -= severance
                        marginLeft += weakest.weeklyWageEur
                        projectedSpend += severance
                        projectedWeeklyCost -= weakest.weeklyWageEur
                        addHire(
                            candidate,
                            "Contratar ${candidate.role} qualidade " +
                                "${candidate.quality} no lugar de ${weakest.quality}.",
                        )
                    }
                }
            }
        }

        return CpuStaffPlan(
            clubId = clubId,
            seasonYear = context.seasonYear,
            epochDay = context.epochDay,
            actions = actions,
            projectedBudgetSpendEur = projectedSpend,
            projectedWeeklyCostEur = projectedWeeklyCost,
            summary = if (actions.isEmpty()) {
                "Comissão no nível do clube ou sem candidato que caiba no " +
                    "orçamento/margem; nenhuma troca nesta revisão."
            } else {
                actions.joinToString(" ") { it.reason }
            },
            nextReviewEpochDay = context.epochDay + CPU_REVIEW_COOLDOWN_DAYS,
        )
    }

    /**
     * Executa o plano pelos mesmos comandos validados do jogador, de
     * forma atômica: se qualquer ação falhar na revalidação (orçamento
     * mudou desde o plano, vaga ocupada etc.), nada é aplicado e o erro
     * tipado volta. Plano vazio também se aplica: carimba a revisão na
     * memória do clube, que é o que segura o cooldown.
     *
     * O orçamento/margem de [context] é consumido ação a ação: luvas,
     * indenização e bônus saem do orçamento; salário novo sai da margem
     * e salário de demitido volta para ela.
     */
    fun applyCpuStaffPlan(
        state: StaffState,
        plan: CpuStaffPlan,
        context: CpuStaffContext,
    ): StaffCommandResult {
        require(plan.clubId == context.clubId) {
            "applyCpuStaffPlan: plano de outro clube"
        }
        val memory = state.clubMemory[context.clubId]
        val lastReview = memory?.lastCpuReviewEpochDay ?: -1L
        val hasVacancy = StaffRole.values().any { role ->
            !role.isScout && state.memberInRole(context.clubId, role) == null
        }
        if (plan.actions.isNotEmpty() && lastReview >= 0L &&
            context.epochDay - lastReview < CPU_REVIEW_COOLDOWN_DAYS && !hasVacancy
        ) {
            return failure(
                StaffError.CpuCooldown(
                    context.clubId, lastReview + CPU_REVIEW_COOLDOWN_DAYS,
                ),
            )
        }

        var current = state
        var budgetLeft = context.budget.availableBudgetEur
        var marginLeft = context.budget.wageMarginWeeklyEur
        val effects = mutableListOf<StaffLedgerEffect>()
        var severanceTotal = 0L
        var replacements = 0
        for (action in plan.actions) {
            val budget = StaffBudgetInput(context.clubId, budgetLeft, marginLeft)
            val result = when (action) {
                is CpuStaffAction.Hire -> hire(
                    current,
                    HireStaffCommand(
                        clubId = context.clubId,
                        candidate = action.candidate,
                        contractSeasons = action.contractSeasons,
                        seasonYear = context.seasonYear,
                        epochDay = context.epochDay,
                        budget = budget,
                    ),
                )
                is CpuStaffAction.Fire -> fire(
                    current,
                    FireStaffCommand(
                        clubId = context.clubId,
                        staffId = action.staffId,
                        seasonYear = context.seasonYear,
                        epochDay = context.epochDay,
                    ),
                )
                is CpuStaffAction.Renew -> renew(
                    current,
                    RenewStaffCommand(
                        clubId = context.clubId,
                        staffId = action.staffId,
                        extraSeasons = action.extraSeasons,
                        newWeeklyWageEur = action.newWeeklyWageEur,
                        seasonYear = context.seasonYear,
                        epochDay = context.epochDay,
                        budget = budget,
                    ),
                )
            }
            when (result) {
                is StaffCommandResult.Failure -> return result
                is StaffCommandResult.Success -> {
                    current = result.state
                    effects += result.effects
                    severanceTotal += result.severanceEur
                    when (action) {
                        is CpuStaffAction.Hire -> {
                            budgetLeft -= action.candidate.effectiveSigningBonusEur
                            marginLeft -= action.candidate.weeklyWageEur
                        }
                        is CpuStaffAction.Fire -> {
                            budgetLeft -= result.severanceEur
                            marginLeft += result.member?.weeklyWageEur ?: 0L
                            replacements++
                        }
                        is CpuStaffAction.Renew -> {
                            budgetLeft -= action.newWeeklyWageEur * RENEWAL_BONUS_WEEKS
                            val oldWage = state.members[action.staffId]
                                ?.weeklyWageEur ?: action.newWeeklyWageEur
                            marginLeft -= action.newWeeklyWageEur - oldWage
                        }
                    }
                }
            }
        }

        val currentMemory = current.clubMemory[context.clubId]
            ?: StaffClubMemory(context.clubId)
        val changesInSeason = if (
            currentMemory.cpuChangesSeasonYear == context.seasonYear
        ) {
            currentMemory.cpuChangesInSeason + replacements
        } else {
            replacements
        }
        // Plano vazio dentro do cooldown não é revisão nova: carimbar
        // aqui empurraria a próxima revisão para sempre se o coordenador
        // chamasse toda semana. Só revisão de verdade (fora do cooldown,
        // primeira, ou com ação de vaga) move o carimbo.
        val stampReview = lastReview < 0L || plan.actions.isNotEmpty() ||
            context.epochDay - lastReview >= CPU_REVIEW_COOLDOWN_DAYS
        val updatedMemory = currentMemory.copy(
            lastCpuReviewEpochDay = if (stampReview) {
                context.epochDay
            } else {
                currentMemory.lastCpuReviewEpochDay
            },
            lastCpuChangeEpochDay = if (replacements > 0) {
                context.epochDay
            } else {
                currentMemory.lastCpuChangeEpochDay
            },
            cpuChangesSeasonYear = context.seasonYear,
            cpuChangesInSeason = changesInSeason,
        )
        val finalState = current.copy(
            clubMemory = current.clubMemory + (context.clubId to updatedMemory),
        )
        return StaffCommandResult.Success(
            state = finalState,
            effects = effects,
            severanceEur = severanceTotal,
        )
    }

    private fun normalizeRegion(regionCode: String): String =
        regionCode.trim().uppercase()

    /** Mesma regra de região do scout existente. */
    private fun isValidRegion(normalizedRegion: String): Boolean =
        normalizedRegion.isNotEmpty() && normalizedRegion.length <= 12 &&
            normalizedRegion.all { it.isLetterOrDigit() || it == '-' || it == '_' }
}
