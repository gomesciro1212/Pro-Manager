package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.Position

/**
 * Pacote de dados versionado: a base de ligas/clubes/jogadores como arquivo,
 * antes de virar base do núcleo ([com.kaiser.promanager.core.model.LeagueBase],
 * [com.kaiser.promanager.core.model.ClubBase],
 * [com.kaiser.promanager.core.model.PlayerBase]).
 *
 * Por que registros próprios em vez de reutilizar as bases direto:
 * - os IDs do pacote são strings estáveis e legíveis (`bra_bah_kanu`,
 *   `everton`, `mls_messi`); os IDs do núcleo são [Long] tipados. A ponte
 *   determinística entre os dois é [DataIdMapping], aplicada no carregamento
 *   ([DataPackageLoader]);
 * - o pacote carrega campos que a base do núcleo não tem (finanças do clube,
 *   contrato/altura/peso/pé do jogador, país por extenso, rodadas da liga) e
 *   nenhum deles pode se perder no caminho;
 * - registro de pacote é dado bruto: faixa e calibração são cobradas pelo
 *   [DataPackageValidator], que lista todas as violações de uma vez. Se o
 *   registro rejeitasse no `init`, o primeiro valor ruim viraria exceção e
 *   as demais violações nunca seriam listadas. A conversão para as bases do
 *   núcleo (que têm invariantes próprias) só acontece com pacote válido.
 *
 * Campos extras de proveniência que a frente de dados gravar num registro
 * são preservados em `extras` sem interpretação: o checksum do arquivo
 * cobre o JSON inteiro, então descartá-los quebraria a conferência e o
 * round-trip. Campo conhecido nunca mora em `extras` (o validador cobra).
 */

enum class PreferredFoot { RIGHT, LEFT, BOTH }

/** Exceção declarada de tamanho de elenco, com motivo e fonte auditáveis. */
data class SquadExceptionRecord(
    val clubId: String,
    /** Tamanho exato do elenco coberto pela exceção. */
    val size: Int,
    val reason: String,
    val source: String,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class LeagueRecord(
    val id: String,
    val name: String,
    val countryCode: String,
    val countryName: String,
    val tier: Int,
    val totalRounds: Int,
    val clubIds: List<String>,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class ClubRecord(
    val id: String,
    val name: String,
    val shortName: String,
    val leagueId: String,
    val countryName: String,
    /** Reputação estrutural, 1..100. */
    val reputation: Int,
    /** Cor primária no formato `#AARRGGBB`. */
    val primaryColorArgb: String,
    /** Cor secundária no formato `#AARRGGBB`. */
    val secondaryColorArgb: String,
    val stadiumName: String?,
    val stadiumCapacity: Int?,
    val transferBudgetEur: Long,
    /**
     * Caixa inicial da carreira nova. Pacote antigo sem o campo decodifica
     * 0 (ausência declarada, nunca inventada no codec); a base v1 deriva
     * por regra registrada no gerador.
     */
    val initialCashEur: Long = 0L,
    /**
     * Custo operacional semanal (estádio, administração, deslocamentos),
     * fora folha de jogadores/comissão e academia, que têm cobrança
     * própria. Pacote antigo sem o campo decodifica 0 (ausência
     * declarada); a base v1 deriva por regra registrada no gerador.
     */
    val operatingCostWeeklyEur: Long = 0L,
    val weeklyWageBudgetEur: Long,
    val fanLoyalty: Int,
    val academyLevel: Int,
    val sponsorName: String?,
    val sponsorWeeklyIncomeEur: Long,
    val ticketPriceEur: Long,
    val foundedYear: Int?,
    /** Conferência/divisão geográfica (MLS), quando a liga usa. */
    val conference: String?,
    val extras: Map<String, JsonValue> = emptyMap(),
)

/** Atributos técnicos brutos do pacote; faixa 1..99 cobrada no validador. */
data class TechnicalAttributesRecord(
    val finishing: Int,
    val passing: Int,
    val dribbling: Int,
    val tackling: Int,
    val heading: Int,
    val crossing: Int,
    val technique: Int,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class PhysicalAttributesRecord(
    val pace: Int,
    val stamina: Int,
    val strength: Int,
    val agility: Int,
    val jumping: Int,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class MentalAttributesRecord(
    val vision: Int,
    val positioning: Int,
    val composure: Int,
    val workRate: Int,
    val leadership: Int,
    val decisionMaking: Int,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class GoalkeeperAttributesRecord(
    val reflexes: Int,
    val handling: Int,
    val aerialReach: Int,
    val oneOnOne: Int,
    val distribution: Int,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class PlayerAttributesRecord(
    val technical: TechnicalAttributesRecord,
    val physical: PhysicalAttributesRecord,
    val mental: MentalAttributesRecord,
    /** Obrigatório para goleiro; deve ser `null` para jogador de linha. */
    val goalkeeper: GoalkeeperAttributesRecord?,
    val extras: Map<String, JsonValue> = emptyMap(),
)

data class PlayerRecord(
    val id: String,
    val name: String,
    val shortName: String,
    val age: Int,
    val nationality: String,
    /** Clube inicial; `null` = agente livre já na base. */
    val clubId: String?,
    val primaryPosition: Position,
    val secondaryPositions: List<Position>,
    val overall: Int,
    val potential: Int,
    val marketValueEur: Long,
    val weeklyWageEur: Long,
    val heightCm: Int,
    val weightKg: Int,
    val preferredFoot: PreferredFoot,
    /** Último ano de temporada do contrato (2028 = até o fim de 2027/28). */
    val contractUntilSeasonYear: Int,
    val contractYearsRemaining: Int,
    val attributes: PlayerAttributesRecord,
    val extras: Map<String, JsonValue> = emptyMap(),
)

/**
 * O pacote inteiro. [checksumSha256] é o checksum declarado no arquivo (ou
 * recalculado pelo editor/codec); a conferência de integridade é do
 * [DataPackageCodec], não do validador de conteúdo.
 */
data class DataPackage(
    val schemaVersion: Int,
    val contentVersion: Int,
    val packageId: String,
    /** Temporada da base, formato `2026/27`. */
    val season: String,
    val changelog: List<String>,
    /**
     * Jogadores que existiam em conteúdo anterior e foram aposentados.
     * Save antigo que referencia um deles só migra com destino declarado
     * (ver [SaveContentCompatibility]); sem destino, a migração é recusada.
     */
    val retiredPlayerIds: List<String>,
    val squadExceptions: List<SquadExceptionRecord>,
    val leagues: List<LeagueRecord>,
    val clubs: List<ClubRecord>,
    val players: List<PlayerRecord>,
    val checksumSha256: String,
    val extras: Map<String, JsonValue> = emptyMap(),
) {
    fun leagueById(id: String): LeagueRecord? = leagues.firstOrNull { it.id == id }

    fun clubById(id: String): ClubRecord? = clubs.firstOrNull { it.id == id }

    fun playerById(id: String): PlayerRecord? = players.firstOrNull { it.id == id }

    /** Tamanho do elenco de cada clube (agente livre não conta). */
    fun squadSizes(): Map<String, Int> {
        val sizes = LinkedHashMap<String, Int>()
        for (club in clubs) {
            if (!sizes.containsKey(club.id)) sizes[club.id] = 0
        }
        for (player in players) {
            val clubId = player.clubId ?: continue
            sizes[clubId] = (sizes[clubId] ?: 0) + 1
        }
        return sizes
    }
}
