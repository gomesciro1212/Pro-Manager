package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.CompetitionId

/**
 * Mapeamento canônico pacote de dados -> competições do núcleo.
 *
 * Fecha a lacuna da auditoria da checklist: quem cria a carreira não declara
 * mais a composição. As 8 ligas vêm dos `clubIds` de cada liga do pacote,
 * ligadas à competição pelo ID estável da liga no pacote (tabela abaixo,
 * nunca por nome exibido, que muda com patrocínio).
 *
 * O que o pacote v1 NÃO tem, declarado em [DeclaredAbsence] em vez de
 * inventado:
 * - divisões geográficas da MLS (o pacote só traz conferência East/West do
 *   formato antigo): vale a regra provisória registrada
 *   [RULE_MLS_PROVISIONAL_DIVISIONS] até a fonte oficial/pacote trazer
 *   `extras["mlsDivision"]` por clube, quando a composição real é usada;
 * - composição dos 8 Estaduais e os 28 clubes só de Estadual (sem campo de
 *   estado no pacote): vale [RULE_ESTADUAL_PROVISIONAL_ROTATION] sobre os
 *   clubes reais do Brasileirão, sem clube inventado, até o pacote trazer
 *   `extras["estadualId"]` em 8 grupos de 6;
 * - lealdade/tempo de clube do jogador: nenhum campo no pacote, nenhum
 *   efeito aplicado em moral inicial ou risco de saída. Quando o campo
 *   existir, a regra entra registrada aqui e no relatório — nunca derivada
 *   de idade/contrato como se fosse lealdade.
 *
 * Nível de academia é campo presente (`academyLevel` 1..5) e sai daqui em
 * [CanonicalWorldComposition.academyLevelByClub] para a criação semear a
 * estrutura da base junto da reputação.
 */

/** Ausência de fonte declarada, com código estável e leitura em PT-BR. */
data class DeclaredAbsence(val code: String, val detailPt: String)

/** Composição completa derivada do pacote, pronta para `createWorld`. */
data class CanonicalWorldComposition(
    val leagueMemberships: Map<CompetitionId, List<ClubId>>,
    val estadualMemberships: Map<CompetitionId, List<ClubId>>,
    val mlsDivisionClubIds: List<List<ClubId>>,
    /** Nível de academia declarado no pacote, por clube (1..5). */
    val academyLevelByClub: Map<ClubId, Int>,
    /** O que a fonte não tinha; composição provisória nunca se disfarça. */
    val absences: List<DeclaredAbsence>,
    /** Regras aplicadas, nomeadas, na ordem em que foram aplicadas. */
    val rulesApplied: List<String>,
)

sealed interface CanonicalMappingResult {
    data class Success(val composition: CanonicalWorldComposition) :
        CanonicalMappingResult

    /** Pacote incompatível com as competições: todos os problemas juntos. */
    data class Failure(val errors: List<String>) : CanonicalMappingResult
}

object CanonicalCompetitionMapping {

    const val RULE_LEAGUES_FROM_PACKAGE: String = "REGRA_LIGAS_DO_PACOTE"
    const val RULE_MLS_REAL_DIVISIONS: String = "REGRA_MLS_DIVISOES_DO_PACOTE"
    const val RULE_MLS_PROVISIONAL_DIVISIONS: String =
        "REGRA_MLS_DIVISOES_PROVISORIAS_POR_CONFERENCIA"
    const val RULE_ESTADUAL_REAL: String = "REGRA_ESTADUAIS_DO_PACOTE"
    const val RULE_ESTADUAL_PROVISIONAL_ROTATION: String =
        "REGRA_ESTADUAIS_ROTACAO_PROVISORIA_BRASILEIRAO"
    const val RULE_ACADEMY_FROM_PACKAGE: String = "REGRA_ACADEMIA_DO_PACOTE"

    const val ABSENCE_MLS_DIVISIONS: String = "MLS_DIVISOES_SEM_FONTE"
    const val ABSENCE_ESTADUAIS: String = "ESTADUAIS_SEM_FONTE"
    const val ABSENCE_PLAYER_LOYALTY: String = "LEALDADE_JOGADOR_SEM_CAMPO"

    /** ID da liga no pacote -> competição do núcleo. Estável; não renomear. */
    private val leagueCompetitionByPackageId: Map<String, CompetitionId> = mapOf(
        "premier_league" to CompetitionDefinitions.PREMIER_LEAGUE.id,
        "championship" to CompetitionDefinitions.CHAMPIONSHIP.id,
        "la_liga" to CompetitionDefinitions.LA_LIGA.id,
        "bundesliga" to CompetitionDefinitions.BUNDESLIGA.id,
        "serie_a" to CompetitionDefinitions.SERIE_A.id,
        "ligue_1" to CompetitionDefinitions.LIGUE_1.id,
        "brasileirao" to CompetitionDefinitions.BRASILEIRAO.id,
        "mls" to CompetitionDefinitions.MLS.id,
    )

    fun derive(loaded: LoadedDataPackage): CanonicalMappingResult {
        val errors = mutableListOf<String>()
        val absences = mutableListOf<DeclaredAbsence>()
        val rules = mutableListOf(RULE_LEAGUES_FROM_PACKAGE)

        val packageLeagueIds = loaded.dataPackage.leagues.map { it.id }
        for (unknown in packageLeagueIds.filter {
            it !in leagueCompetitionByPackageId
        }) {
            errors += "Liga do pacote sem competição canônica: '$unknown'."
        }
        for (missing in leagueCompetitionByPackageId.keys.filter {
            it !in packageLeagueIds
        }) {
            errors += "Liga canônica ausente no pacote: '$missing'."
        }
        if (packageLeagueIds.size != packageLeagueIds.distinct().size) {
            errors += "Pacote com liga duplicada."
        }
        if (errors.isNotEmpty()) return CanonicalMappingResult.Failure(errors)

        val leagueMemberships = LinkedHashMap<CompetitionId, List<ClubId>>()
        for (definition in CompetitionDefinitions.LEAGUES) {
            val packageLeagueId = leagueCompetitionByPackageId.entries
                .first { it.value == definition.id }.key
            val record = loaded.dataPackage.leagueById(packageLeagueId)
                ?: continue
            if (record.clubIds.size != definition.expectedClubCount) {
                errors += "${definition.name} espera " +
                    "${definition.expectedClubCount} clubes, pacote traz " +
                    "${record.clubIds.size}."
            }
            if (record.clubIds.size != record.clubIds.distinct().size) {
                errors += "${definition.name} tem clube duplicado no pacote."
            }
            val clubIds = mutableListOf<ClubId>()
            for (packageClubId in record.clubIds) {
                val clubId = loaded.clubIdsByPackageId[packageClubId]
                if (clubId == null) {
                    errors += "Clube '$packageClubId' da liga " +
                        "'$packageLeagueId' não existe no pacote."
                    continue
                }
                val clubRecord = loaded.clubRecords[clubId]
                if (clubRecord != null && clubRecord.leagueId != packageLeagueId) {
                    errors += "Clube '$packageClubId' está listado em " +
                        "'$packageLeagueId', mas declara liga " +
                        "'${clubRecord.leagueId}'."
                }
                clubIds += clubId
            }
            leagueMemberships[definition.id] = clubIds
        }
        val allLeagueClubs = leagueMemberships.values.flatten()
        if (allLeagueClubs.size != allLeagueClubs.distinct().size) {
            errors += "Há clube em mais de uma liga no pacote."
        }

        val academyLevelByClub = LinkedHashMap<ClubId, Int>()
        for ((clubId, record) in loaded.clubRecords) {
            if (record.academyLevel !in 1..5) {
                errors += "Clube '${record.id}' com academyLevel fora de " +
                    "1..5: ${record.academyLevel}."
            } else {
                academyLevelByClub[clubId] = record.academyLevel
            }
        }
        if (errors.isNotEmpty()) return CanonicalMappingResult.Failure(errors)
        rules += RULE_ACADEMY_FROM_PACKAGE

        val mlsClubIds = leagueMemberships.getValue(CompetitionDefinitions.MLS.id)
        val mlsDivisions = mlsDivisions(loaded, mlsClubIds, absences, rules)

        val brasileiraoClubIds =
            leagueMemberships.getValue(CompetitionDefinitions.BRASILEIRAO.id)
        val estaduais = estaduais(loaded, brasileiraoClubIds, absences, rules)

        if (!hasPlayerLoyaltyField(loaded)) {
            absences += DeclaredAbsence(
                code = ABSENCE_PLAYER_LOYALTY,
                detailPt = "O pacote não traz lealdade nem tempo de clube " +
                    "do jogador; nenhum efeito foi aplicado em moral " +
                    "inicial ou risco de saída.",
            )
        }

        return CanonicalMappingResult.Success(
            CanonicalWorldComposition(
                leagueMemberships = leagueMemberships,
                estadualMemberships = estaduais,
                mlsDivisionClubIds = mlsDivisions,
                academyLevelByClub = academyLevelByClub,
                absences = absences,
                rulesApplied = rules,
            ),
        )
    }

    /**
     * Divisões da MLS: reais quando todo clube declara
     * `extras["mlsDivision"]` em 5 grupos de 6; senão, provisórias por
     * conferência — Eastern e Western ordenadas por ID do pacote e
     * distribuídas em rodízio, 3 de cada conferência por divisão. É regra
     * de nascimento declarada, não a geografia oficial.
     */
    private fun mlsDivisions(
        loaded: LoadedDataPackage,
        mlsClubIds: List<ClubId>,
        absences: MutableList<DeclaredAbsence>,
        rules: MutableList<String>,
    ): List<List<ClubId>> {
        val declared = mlsClubIds.groupBy { clubId ->
            (loaded.clubRecords[clubId]?.extras?.get("mlsDivision")
                as? JsonValue.JsonString)?.value
        }
        val realGroups = declared.entries
            .filter { it.key != null }
            .sortedBy { it.key }
            .map { it.value }
        if (declared.keys.none { it == null } &&
            realGroups.size == 5 && realGroups.all { it.size == 6 }
        ) {
            rules += RULE_MLS_REAL_DIVISIONS
            return realGroups.map { group -> group.sortedByPackageId(loaded) }
        }

        absences += DeclaredAbsence(
            code = ABSENCE_MLS_DIVISIONS,
            detailPt = "O pacote não traz as 5 divisões geográficas da MLS " +
                "(só a conferência do formato antigo); divisões provisórias " +
                "por rodízio de conferência até a fonte oficial.",
        )
        rules += RULE_MLS_PROVISIONAL_DIVISIONS
        val divisions = List(5) { mutableListOf<ClubId>() }
        val byConference = mlsClubIds.groupBy { clubId ->
            loaded.clubRecords[clubId]?.conference ?: ""
        }
        for (conference in byConference.keys.sorted()) {
            val clubs = byConference.getValue(conference)
                .sortedByPackageId(loaded)
            for ((index, clubId) in clubs.withIndex()) {
                divisions[index % 5] += clubId
            }
        }
        // Conferência ausente/inesperada não pode quebrar o formato: o que
        // sobrar fora de 6 por divisão é redistribuído em ordem de ID.
        val flat = divisions.flatten()
        if (flat.size != mlsClubIds.size ||
            divisions.any { it.size != 6 }
        ) {
            val ordered = mlsClubIds.sortedByPackageId(loaded)
            return List(5) { division ->
                ordered.filterIndexed { index, _ -> index % 5 == division }
            }
        }
        return divisions.map { it.sortedByPackageId(loaded) }
    }

    /**
     * Estaduais: reais quando o pacote declara `extras["estadualId"]` em 8
     * grupos de 6 (incluindo os clubes só de Estadual); senão, rotação
     * provisória determinística sobre os 20 clubes reais do Brasileirão —
     * estadual i recebe os índices (2i + 3j) mod 20, j=0..5, distintos por
     * construção. Nenhum clube é inventado; a composição real e os 28
     * clubes inferiores aguardam a fonte (PR #7/checkout limpo).
     */
    private fun estaduais(
        loaded: LoadedDataPackage,
        brasileiraoClubIds: List<ClubId>,
        absences: MutableList<DeclaredAbsence>,
        rules: MutableList<String>,
    ): Map<CompetitionId, List<ClubId>> {
        val declared = loaded.clubRecords.values
            .mapNotNull { record ->
                val estadualId = (record.extras["estadualId"]
                    as? JsonValue.JsonString)?.value ?: return@mapNotNull null
                val clubId = loaded.clubIdsByPackageId[record.id]
                    ?: return@mapNotNull null
                estadualId to clubId
            }
            .groupBy({ it.first }, { it.second })
        val realGroups = declared.entries.sortedBy { it.key }.map { it.value }
        if (realGroups.size == 8 && realGroups.all { it.size == 6 }) {
            rules += RULE_ESTADUAL_REAL
            return CompetitionDefinitions.ESTADUAIS
                .mapIndexed { index, definition ->
                    definition.id to realGroups[index].sortedByPackageId(loaded)
                }
                .toMap()
        }

        absences += DeclaredAbsence(
            code = ABSENCE_ESTADUAIS,
            detailPt = "O pacote não traz a composição dos Estaduais nem os " +
                "28 clubes só de Estadual; rotação provisória sobre os " +
                "clubes reais do Brasileirão até a fonte chegar.",
        )
        rules += RULE_ESTADUAL_PROVISIONAL_ROTATION
        val ordered = brasileiraoClubIds.sortedByPackageId(loaded)
        return CompetitionDefinitions.ESTADUAIS
            .mapIndexed { index, definition ->
                val clubs = (0 until 6).map { j ->
                    ordered[(2 * index + 3 * j) % ordered.size]
                }
                definition.id to clubs
            }
            .toMap()
    }

    private fun hasPlayerLoyaltyField(loaded: LoadedDataPackage): Boolean =
        loaded.playerRecords.values.any { record ->
            record.extras.keys.any { key ->
                key in LOYALTY_EXTRA_KEYS
            }
        }

    private fun List<ClubId>.sortedByPackageId(
        loaded: LoadedDataPackage,
    ): List<ClubId> = sortedBy { clubId ->
        loaded.clubRecords[clubId]?.id ?: clubId.value.toString()
    }

    private val LOYALTY_EXTRA_KEYS: Set<String> = setOf(
        "loyalty", "playerLoyalty", "yearsAtClub", "tenureYears",
        "lealdade", "tempoDeClubeAnos",
    )
}
