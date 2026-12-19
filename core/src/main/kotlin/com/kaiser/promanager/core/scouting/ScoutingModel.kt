package com.kaiser.promanager.core.scouting

import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.ScoutRecommendation

/**
 * Contrato público do scout: comandos validados com erro tipado e leituras
 * que nunca expõem a verdade interna de jogador não observado.
 *
 * Regra de informação (documento-mestre 3.2, decisão do Kaiser): o overall
 * atual é **exato e sempre visível**; potencial e atributos só aparecem como
 * [EstimateRange] cuja largura mínima e confiança máxima são função do
 * conhecimento acumulado do clube sobre o jogador. Nenhum DTO deste arquivo
 * carrega potencial/atributo verdadeiro — a busca pública expõe só nome,
 * clube, posição, idade, nacionalidade e overall exato.
 */

/** Por que um comando de scout foi rejeitado. Erro tipado, nunca exceção. */
sealed interface ScoutingError {
    val message: String

    data class ClubNotFound(val clubId: ClubId) : ScoutingError {
        override val message: String get() = "Clube desconhecido: ${clubId.value}."
    }

    data class PlayerNotFound(val playerId: PlayerId) : ScoutingError {
        override val message: String get() = "Jogador desconhecido na carreira: ${playerId.value}."
    }

    data class PlayerBaseNotFound(val playerId: PlayerId) : ScoutingError {
        override val message: String get() = "Base do jogador desconhecida: ${playerId.value}."
    }

    data class ScoutNotFound(val scoutId: String) : ScoutingError {
        override val message: String get() = "Olheiro desconhecido: $scoutId."
    }

    data class ScoutNotInClub(val scoutId: String, val clubId: ClubId) : ScoutingError {
        override val message: String
            get() = "Olheiro $scoutId não pertence ao clube ${clubId.value}."
    }

    data class MissionNotFound(val missionId: String) : ScoutingError {
        override val message: String get() = "Missão desconhecida: $missionId."
    }

    data class MissionAlreadyCompleted(val missionId: String) : ScoutingError {
        override val message: String get() = "Missão $missionId já foi concluída."
    }

    data class InvalidLevel(val level: Int) : ScoutingError {
        override val message: String get() = "Nível de olheiro fora de 1..5: $level."
    }

    class InvalidName : ScoutingError {
        override val message: String get() = "Nome do olheiro vazio."
    }

    data class InvalidRegion(val regionCode: String) : ScoutingError {
        override val message: String get() = "Região inválida: '$regionCode'."
    }

    data class InvalidContractYears(val years: Int) : ScoutingError {
        override val message: String get() = "Contrato de olheiro fora de 1..5 anos: $years."
    }

    data class ScoutCapReached(val clubId: ClubId, val cap: Int) : ScoutingError {
        override val message: String
            get() = "Clube ${clubId.value} já tem o teto de $cap olheiros."
    }

    /** Olheiro já está numa missão ativa; cancele a missão antes. */
    data class ScoutBusy(val scoutId: String, val missionId: String) : ScoutingError {
        override val message: String
            get() = "Olheiro $scoutId está na missão ativa $missionId."
    }

    data class InvalidDuration(val durationDays: Int) : ScoutingError {
        override val message: String get() = "Duração de missão fora de 7..56 dias: $durationDays."
    }

    data class InvalidDate(val detail: String) : ScoutingError {
        override val message: String get() = detail
    }

    /** Jogador do próprio clube não é alvo de scout/shortlist. */
    data class OwnPlayer(val playerId: PlayerId) : ScoutingError {
        override val message: String
            get() = "Jogador ${playerId.value} já é do clube; não é alvo de scout."
    }

    data class AlreadyObservedToday(val playerId: PlayerId) : ScoutingError {
        override val message: String
            get() = "Jogador ${playerId.value} já foi observado pelo clube hoje."
    }

    /** Relatório exige observação prévia: sem conhecimento não há relatório. */
    data class NoKnowledge(val playerId: PlayerId) : ScoutingError {
        override val message: String
            get() = "Sem observação do jogador ${playerId.value}; relatório impossível."
    }

    data class AlreadyShortlisted(val playerId: PlayerId) : ScoutingError {
        override val message: String get() = "Jogador ${playerId.value} já está na shortlist."
    }

    data class NotShortlisted(val playerId: PlayerId) : ScoutingError {
        override val message: String get() = "Jogador ${playerId.value} não está na shortlist."
    }

    data class InvalidPriority(val priority: Int) : ScoutingError {
        override val message: String get() = "Prioridade fora de 1..5: $priority."
    }
}

/** Resultado de comando de scout: sucesso com a carreira nova, ou erro tipado. */
sealed interface ScoutingResult {
    data class Success(
        val career: CareerState,
        val scoutId: String? = null,
        val missionId: String? = null,
        val reportId: String? = null,
    ) : ScoutingResult

    data class Failure(val error: ScoutingError) : ScoutingResult
}

/**
 * Linha da busca pública: só informação pública + overall exato.
 * Não há potencial nem atributo aqui — por construção, não por filtro.
 */
data class PublicPlayerView(
    val playerId: PlayerId,
    val name: String,
    /** Clube atual; `null` = agente livre. */
    val clubId: ClubId?,
    val clubName: String?,
    val position: Position,
    val secondaryPositions: Set<Position>,
    /** Idade da base de dados (a idade corrente não vive no estado). */
    val age: Int,
    val nationalityCode: String,
    /** Overall atual exato, sempre visível. */
    val overall: Int,
)

/** Filtros da busca pública. Todos opcionais; combinam com E. */
data class PublicSearchFilter(
    val position: Position? = null,
    /** Região: nacionalidade do jogador ou país da liga do clube dele. */
    val regionCode: String? = null,
    val maxAge: Int? = null,
    val minOverall: Int? = null,
    val maxOverall: Int? = null,
    val nameQuery: String? = null,
    /** Exclui jogadores deste clube (ex.: o clube do treinador). */
    val excludeClubId: ClubId? = null,
    val limit: Int = 200,
)

/**
 * Estimativa que um clube tem de um jogador: overall exato, potencial e
 * atributos só em faixa, confiança limitada pelo conhecimento e encaixe
 * estimado no preset do clube (derivado dos pontos médios estimados,
 * nunca dos atributos verdadeiros).
 */
data class PlayerEstimateView(
    val clubId: ClubId,
    val playerId: PlayerId,
    val name: String,
    val position: Position,
    val age: Int,
    /** Overall atual exato. */
    val overall: Int,
    val estimatedPotential: EstimateRange,
    /** Faixas por nome estável de atributo (ex.: "finishing"). */
    val estimatedAttributes: Map<String, EstimateRange>,
    /** 0..100, nunca acima do teto que o conhecimento permite. */
    val confidence: Int,
    /** Encaixe estimado no preset do clube, 0..100. */
    val presetFit: Int,
    /** Conhecimento acumulado do clube, 0..1000. */
    val knowledgeMilli: Int,
    val observations: Int,
    val lastObservedEpochDay: Long,
)

/**
 * Linha de comparação entre alvos: montada só com informação pública,
 * overall exato e estimativas do clube. O [score] deriva das estimativas
 * (ponto médio do potencial, encaixe, confiança), nunca da verdade.
 */
data class ComparisonRow(
    val playerId: PlayerId,
    val name: String,
    val clubId: ClubId?,
    val position: Position,
    val age: Int,
    val overall: Int,
    val estimatedPotential: EstimateRange,
    val confidence: Int,
    val presetFit: Int,
    val knowledgeMilli: Int,
    val observations: Int,
    val shortlistPriority: Int?,
    /** 0..100, derivado só de estimativas. */
    val score: Int,
)

/**
 * Interesse auditável de um clube (tipicamente da IA) num jogador que ele
 * descobriu e observou. É a ponte para a integração abrir negociação pelo
 * mesmo `MarketEngine` do jogador — interesse não move jogador, não reserva
 * dinheiro e não fura janela/orçamento; só diz quem quer quem, por quê
 * (necessidade da linha + encaixe no preset) e com que confiança.
 */
data class ClubInterest(
    val clubId: ClubId,
    val playerId: PlayerId,
    /** Overall exato do alvo. */
    val overall: Int,
    val estimatedPotential: EstimateRange,
    val confidence: Int,
    /** Encaixe estimado no preset do clube interessado, 0..100. */
    val presetFit: Int,
    /** Necessidade da linha do alvo no elenco do interessado, 0..100. */
    val need: Int,
    /** Interesse composto, 0..100. */
    val interestScore: Int,
    val observations: Int,
    val recommendation: ScoutRecommendation,
    /** Motivo legível, para auditoria/UI. */
    val reason: String,
)
