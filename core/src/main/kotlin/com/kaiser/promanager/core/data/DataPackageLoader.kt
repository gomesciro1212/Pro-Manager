package com.kaiser.promanager.core.data

import com.kaiser.promanager.core.model.ClubBase
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.LeagueBase
import com.kaiser.promanager.core.model.LeagueId
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.TechnicalAttributes

/**
 * Ponte estável entre o ID string do pacote (`bra_bah_kanu`) e o ID [Long]
 * tipado do núcleo/save.
 *
 * O save grava só o ID numérico; o pacote só conhece o ID string. Para um
 * save antigo continuar resolvendo contra um pacote novo sem manifesto
 * lateral, o numérico precisa ser função determinística do string, igual
 * em qualquer versão de conteúdo: FNV-1a 64 sobre `tipo:id` em UTF-8, com
 * o bit de sinal limpo (ID do núcleo é positivo). Inserir/remover outro
 * jogador nunca muda o numérico de ninguém — diferente de índice ordenado,
 * que deslocaria todos os IDs seguintes e quebraria todo save.
 *
 * Colisão de hash entre dois IDs do mesmo tipo é violação de validação
 * ([DataPackageViolation.NumericIdCollision]): pacote colidido não carrega,
 * em vez de dois jogadores dividirem a mesma identidade no save.
 */
object DataIdMapping {
    fun playerId(packagePlayerId: String): PlayerId = PlayerId(stableHash("player", packagePlayerId))

    fun clubId(packageClubId: String): ClubId = ClubId(stableHash("club", packageClubId))

    fun leagueId(packageLeagueId: String): LeagueId = LeagueId(stableHash("league", packageLeagueId))

    private fun stableHash(kind: String, packageId: String): Long {
        // FNV-1a 64: offset basis e primo da especificação.
        var hash = -3750763034362895579L // 0xcbf29ce484222325
        val prime = 1099511628211L // 0x100000001b3
        for (byte in "$kind:$packageId".encodeToByteArray()) {
            hash = hash xor (byte.toLong() and 0xFFL)
            hash *= prime
        }
        val positive = hash and Long.MAX_VALUE
        return if (positive == 0L) 1L else positive
    }
}

/**
 * Pacote validado e convertido para as bases do núcleo, sem perder campo:
 * o que a base não carrega (finanças do clube, contrato/altura/peso/pé do
 * jogador, país por extenso/rodadas da liga) continua acessível pelo
 * registro original, indexado pelo ID do núcleo e pelo ID do pacote.
 */
data class LoadedDataPackage(
    val dataPackage: DataPackage,
    val leagues: Map<LeagueId, LeagueBase>,
    val clubs: Map<ClubId, ClubBase>,
    val players: Map<PlayerId, PlayerBase>,
    val leagueRecords: Map<LeagueId, LeagueRecord>,
    val clubRecords: Map<ClubId, ClubRecord>,
    val playerRecords: Map<PlayerId, PlayerRecord>,
    /** ID do pacote -> ID do núcleo, por tipo. */
    val leagueIdsByPackageId: Map<String, LeagueId>,
    val clubIdsByPackageId: Map<String, ClubId>,
    val playerIdsByPackageId: Map<String, PlayerId>,
) {
    val contentVersion: Int get() = dataPackage.contentVersion

    /** ID string do pacote a partir do ID do núcleo; `null` se não é do pacote. */
    fun packagePlayerId(playerId: PlayerId): String? = playerRecords[playerId]?.id

    fun packageClubId(clubId: ClubId): String? = clubRecords[clubId]?.id

    fun packageLeagueId(leagueId: LeagueId): String? = leagueRecords[leagueId]?.id
}

sealed interface DataPackageLoadResult {
    data class Success(val loaded: LoadedDataPackage) : DataPackageLoadResult

    /** Pacote inválido não carrega pela metade: todas as violações juntas. */
    data class Failure(val violations: List<DataPackageViolation>) : DataPackageLoadResult
}

/**
 * Carregamento do pacote no núcleo. Valida primeiro ([DataPackageValidator]);
 * só pacote sem violação vira base. É aqui que as invariantes das bases
 * (faixas, goleiro com bloco etc.) são satisfeitas por construção — o
 * validador já cobrou cada uma delas como violação tipada.
 */
object DataPackageLoader {
    fun load(dataPackage: DataPackage): DataPackageLoadResult {
        val violations = DataPackageValidator.validate(dataPackage)
        if (violations.isNotEmpty()) return DataPackageLoadResult.Failure(violations)

        val leagueIds = dataPackage.leagues.associate { it.id to DataIdMapping.leagueId(it.id) }
        val clubIds = dataPackage.clubs.associate { it.id to DataIdMapping.clubId(it.id) }
        val playerIds = dataPackage.players.associate { it.id to DataIdMapping.playerId(it.id) }

        val leagues = LinkedHashMap<LeagueId, LeagueBase>()
        val leagueRecords = LinkedHashMap<LeagueId, LeagueRecord>()
        for (league in dataPackage.leagues) {
            val coreId = leagueIds.getValue(league.id)
            leagues[coreId] = LeagueBase(
                id = coreId,
                name = league.name,
                countryCode = league.countryCode,
                tier = league.tier,
                clubIds = league.clubIds.map { clubIds.getValue(it) },
            )
            leagueRecords[coreId] = league
        }

        val clubs = LinkedHashMap<ClubId, ClubBase>()
        val clubRecords = LinkedHashMap<ClubId, ClubRecord>()
        for (club in dataPackage.clubs) {
            val coreId = clubIds.getValue(club.id)
            clubs[coreId] = ClubBase(
                id = coreId,
                name = club.name,
                shortName = club.shortName,
                leagueId = leagueIds.getValue(club.leagueId),
                reputation = club.reputation,
                primaryColorArgb = parseColorArgb(club.primaryColorArgb),
                secondaryColorArgb = parseColorArgb(club.secondaryColorArgb),
                stadiumName = club.stadiumName,
                stadiumCapacity = club.stadiumCapacity,
            )
            clubRecords[coreId] = club
        }

        val players = LinkedHashMap<PlayerId, PlayerBase>()
        val playerRecords = LinkedHashMap<PlayerId, PlayerRecord>()
        for (player in dataPackage.players) {
            val coreId = playerIds.getValue(player.id)
            players[coreId] = PlayerBase(
                id = coreId,
                name = player.name,
                age = player.age,
                nationalityCode = player.nationality,
                clubId = player.clubId?.let { clubIds.getValue(it) },
                primaryPosition = player.primaryPosition,
                secondaryPositions = player.secondaryPositions.toSet(),
                overall = player.overall,
                potential = player.potential,
                marketValueEur = player.marketValueEur,
                weeklyWageEur = player.weeklyWageEur,
                attributes = PlayerAttributes(
                    technical = TechnicalAttributes(
                        finishing = player.attributes.technical.finishing,
                        passing = player.attributes.technical.passing,
                        dribbling = player.attributes.technical.dribbling,
                        tackling = player.attributes.technical.tackling,
                        heading = player.attributes.technical.heading,
                        crossing = player.attributes.technical.crossing,
                        technique = player.attributes.technical.technique,
                    ),
                    physical = PhysicalAttributes(
                        pace = player.attributes.physical.pace,
                        stamina = player.attributes.physical.stamina,
                        strength = player.attributes.physical.strength,
                        agility = player.attributes.physical.agility,
                        jumping = player.attributes.physical.jumping,
                    ),
                    mental = MentalAttributes(
                        vision = player.attributes.mental.vision,
                        positioning = player.attributes.mental.positioning,
                        composure = player.attributes.mental.composure,
                        workRate = player.attributes.mental.workRate,
                        leadership = player.attributes.mental.leadership,
                        decisionMaking = player.attributes.mental.decisionMaking,
                    ),
                    goalkeeper = player.attributes.goalkeeper?.let { gk ->
                        GoalkeeperAttributes(
                            reflexes = gk.reflexes,
                            handling = gk.handling,
                            aerialReach = gk.aerialReach,
                            oneOnOne = gk.oneOnOne,
                            distribution = gk.distribution,
                        )
                    },
                ),
            )
            playerRecords[coreId] = player
        }

        return DataPackageLoadResult.Success(
            LoadedDataPackage(
                dataPackage = dataPackage,
                leagues = leagues,
                clubs = clubs,
                players = players,
                leagueRecords = leagueRecords,
                clubRecords = clubRecords,
                playerRecords = playerRecords,
                leagueIdsByPackageId = leagueIds,
                clubIdsByPackageId = clubIds,
                playerIdsByPackageId = playerIds,
            ),
        )
    }

    /** `#AARRGGBB` (formato já validado) -> [Int] ARGB do núcleo. */
    internal fun parseColorArgb(color: String): Int =
        color.removePrefix("#").toLong(16).toInt()
}
