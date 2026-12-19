package com.kaiser.promanager.core.save

import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.competition.MatchResult
import com.kaiser.promanager.core.competition.StandingRow
import com.kaiser.promanager.core.competition.Standings
import com.kaiser.promanager.core.model.AcademyIntakeRecord
import com.kaiser.promanager.core.model.AcademyState
import com.kaiser.promanager.core.model.BoardConfidenceCause
import com.kaiser.promanager.core.model.BoardConfidenceEvent
import com.kaiser.promanager.core.model.BoardInterviewAnswer
import com.kaiser.promanager.core.model.BoardInterviewContext
import com.kaiser.promanager.core.model.BoardInterviewState
import com.kaiser.promanager.core.model.BoardInterviewStatus
import com.kaiser.promanager.core.model.BoardObjective
import com.kaiser.promanager.core.model.BoardObjectiveConsequence
import com.kaiser.promanager.core.model.BoardObjectiveKind
import com.kaiser.promanager.core.model.BoardObjectiveMetric
import com.kaiser.promanager.core.model.BoardObjectiveStatus
import com.kaiser.promanager.core.model.BoardPressureLevel
import com.kaiser.promanager.core.model.BoardPressureState
import com.kaiser.promanager.core.model.BoardState
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubCareerState
import com.kaiser.promanager.core.model.ClubDevelopmentState
import com.kaiser.promanager.core.model.ClubEmploymentState
import com.kaiser.promanager.core.model.ClubFinanceState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.model.ClubTacticsState
import com.kaiser.promanager.core.model.ClubTenure
import com.kaiser.promanager.core.model.CompetitionId
import com.kaiser.promanager.core.model.ContractState
import com.kaiser.promanager.core.model.CpuManager
import com.kaiser.promanager.core.model.DevelopmentState
import com.kaiser.promanager.core.model.EstimateRange
import com.kaiser.promanager.core.model.FinanceEntryType
import com.kaiser.promanager.core.model.FinanceLedgerEntry
import com.kaiser.promanager.core.model.FinancialHealth
import com.kaiser.promanager.core.model.Formation
import com.kaiser.promanager.core.model.GoalkeeperAttributes
import com.kaiser.promanager.core.model.InboxMessage
import com.kaiser.promanager.core.model.InboxState
import com.kaiser.promanager.core.model.IndividualTrainingFocus
import com.kaiser.promanager.core.model.InjuryState
import com.kaiser.promanager.core.model.InstallmentState
import com.kaiser.promanager.core.model.JobObjective
import com.kaiser.promanager.core.model.JobOffer
import com.kaiser.promanager.core.model.JobOfferStatus
import com.kaiser.promanager.core.model.LineupSlot
import com.kaiser.promanager.core.model.LoanState
import com.kaiser.promanager.core.model.ManagementState
import com.kaiser.promanager.core.model.ManagerAward
import com.kaiser.promanager.core.model.ManagerCareerHistory
import com.kaiser.promanager.core.model.ManagerIdentity
import com.kaiser.promanager.core.model.ManagerMarketState
import com.kaiser.promanager.core.model.ManagerRecordEntry
import com.kaiser.promanager.core.model.ManagerSeasonRecord
import com.kaiser.promanager.core.model.MarketState
import com.kaiser.promanager.core.model.MentalAttributes
import com.kaiser.promanager.core.model.MessageDecision
import com.kaiser.promanager.core.model.MessageDecisionKind
import com.kaiser.promanager.core.model.MessageDecisionOption
import com.kaiser.promanager.core.model.MessageDecisionStatus
import com.kaiser.promanager.core.model.MessageEffect
import com.kaiser.promanager.core.model.MessageEffectKind
import com.kaiser.promanager.core.model.MessagePriority
import com.kaiser.promanager.core.model.MessageSourceKind
import com.kaiser.promanager.core.model.NegotiationKind
import com.kaiser.promanager.core.model.NegotiationState
import com.kaiser.promanager.core.model.NegotiationStatus
import com.kaiser.promanager.core.model.NegotiationTerms
import com.kaiser.promanager.core.model.OfferRecord
import com.kaiser.promanager.core.model.PhysicalAttributes
import com.kaiser.promanager.core.model.PlayerAttributes
import com.kaiser.promanager.core.model.PlayerBase
import com.kaiser.promanager.core.model.PlayerCareerState
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.model.PlayerKnowledgeState
import com.kaiser.promanager.core.model.PlayerExitReason
import com.kaiser.promanager.core.model.PlayerExitRecord
import com.kaiser.promanager.core.model.Position
import com.kaiser.promanager.core.model.RetirementAnnouncement
import com.kaiser.promanager.core.model.RetirementState
import com.kaiser.promanager.core.model.RoleInstruction
import com.kaiser.promanager.core.model.ScoutMissionState
import com.kaiser.promanager.core.model.ScoutRecommendation
import com.kaiser.promanager.core.model.ScoutReportState
import com.kaiser.promanager.core.model.ScoutSpecialty
import com.kaiser.promanager.core.model.ScoutState
import com.kaiser.promanager.core.model.ScoutingState
import com.kaiser.promanager.core.model.SeasonStats
import com.kaiser.promanager.core.model.SetPieceDuty
import com.kaiser.promanager.core.model.ShortlistEntryState
import com.kaiser.promanager.core.model.SquadRole
import com.kaiser.promanager.core.model.StaffClubMemory
import com.kaiser.promanager.core.model.StaffMember
import com.kaiser.promanager.core.model.StaffRole
import com.kaiser.promanager.core.model.StaffSpecialty
import com.kaiser.promanager.core.model.StaffState
import com.kaiser.promanager.core.model.SuspensionState
import com.kaiser.promanager.core.model.TechnicalAttributes
import com.kaiser.promanager.core.model.TenureEndReason
import com.kaiser.promanager.core.model.TrainingFocus
import com.kaiser.promanager.core.model.TrainingIntensity
import com.kaiser.promanager.core.model.TrainingReportEntry
import com.kaiser.promanager.core.model.TrainingReportFlag
import com.kaiser.promanager.core.model.TransferRecord
import com.kaiser.promanager.core.model.WeeklyTrainingPlan
import com.kaiser.promanager.core.model.WeeklyTrainingReport
import com.kaiser.promanager.core.model.YouthOrigin
import com.kaiser.promanager.core.model.YouthPlayerState
import com.kaiser.promanager.core.model.YouthStatus
import com.kaiser.promanager.core.rng.DeterministicRng
import com.kaiser.promanager.core.rng.RngStateSnapshot
import com.kaiser.promanager.core.season.CompetitionPhase
import com.kaiser.promanager.core.season.CompetitionPrizePolicy
import com.kaiser.promanager.core.season.CompetitionSeasonState
import com.kaiser.promanager.core.season.CompetitionSeasonSummary
import com.kaiser.promanager.core.season.MatchOutcome
import com.kaiser.promanager.core.season.MatchStage
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.season.SeasonEvent
import com.kaiser.promanager.core.season.SeasonEventType
import com.kaiser.promanager.core.season.SeasonWorldState

/**
 * Save versionado: codec de texto determinístico, sem dependência externa
 * de serialização.
 *
 * Formato (v10):
 * ```
 * PM-SAVE
 * schemaVersion=10
 * contentVersion=1
 * engineVersion=5
 * rngVersion=1
 * checksum=<16 hex, FNV-1a 64 do payload gravado em UTF-8>
 * <payload compacto: ver abaixo>
 * ```
 * O payload lógico é o mesmo do v9 (linhas chave=valor, ordem fixa,
 * mapas ordenados por ID/nome, listas na ordem do estado, strings em
 * hex UTF-8, primeira linha `save.kind=career|world`). O v10 grava esse
 * payload numa camada compacta reversível, sem perder informação:
 * - dicionário de IDs longos (segmento numérico de chave com 9+ dígitos:
 *   jogador/clube gerado ou hash do pacote) nas linhas iniciais
 *   `ids.<n>=id,id,...` (100 por linha, ordem numérica crescente); no
 *   resto do payload o ID vira o token `#<índice>` (segmento de chave ou
 *   token de valor delimitado por `,;:+`);
 * - delta de prefixo de chave: linha `<c>:<resto>=valor` repete os `c`
 *   primeiros segmentos da chave anterior e grava só o resto (a maioria
 *   das linhas é campo seguinte da mesma entidade); chave sem prefixo
 *   comum vai inteira;
 * - dicionário de tokens frequentes (segmento de chave ou token de
 *   valor com 6+ caracteres e 8+ ocorrências gravadas, até 512, maior
 *   economia primeiro) nas linhas `tok.<n>=token,token,...` (50 por
 *   linha); o token vira `@<índice>`. É o que corta nome de campo,
 *   nome de atributo estimado, enum e texto-modelo repetidos;
 * - texto hex longo (8+ dígitos hex com alguma letra a-f) fora do
 *   dicionário vira `!<base64url sem padding dos mesmos bytes>`.
 * Medido no mundo real (pacote v1, Middlesbrough): v9 tinha 13,7 MB no
 * dia 0, 16,9 MB no dia 7 e 20,8 MB no dia 14, com jogadores em
 * 39-57% e o crescimento vindo de knowledge de scout, relatórios de
 * treino e ledger — quase tudo prefixo de chave, ID de 19 dígitos e
 * token repetido por linha. A camada corta o payload gravado para
 * ~28-29% do v9 no mesmo estado (3,9/6,0 MB nos dias 0/14), mantendo
 * o save em texto inspecionável (dicionários no topo resolvem ID e
 * token) e os leitores de seção intactos: o decode expande para as
 * linhas lógicas e valida como antes, inclusive chave
 * desconhecida/duplicada. `#`, `@` e `!` não existem no payload lógico
 * (hex/enum/número/data), então os marcadores são inequívocos.
 * Determinístico: o mesmo estado sempre gera o mesmo texto, byte a byte —
 * é o que permite testar round-trip e comparar saves por hash. A ordem de
 * inserção dos mapas (competições, memberships, idades, políticas,
 * jogadores, clubes, streams, diretorias, comissão, memória da CPU,
 * reputação dinâmica) e dos conjuntos (chaves processadas, anos) nunca
 * muda o texto: mapas e conjuntos são gravados ordenados pela chave;
 * listas com semântica de ordem (clubes da competição, fixtures,
 * classificados, ledger, temporadas concluídas, objetivos, histórico de
 * confiança, mensagens, passagens e propostas) são gravadas na ordem do
 * estado, que é a ordem cronológica/de criação que os motores mantêm.
 *
 * Versões gravadas e o que cada uma protege:
 * - schemaVersion: o formato deste arquivo (layout das chaves).
 * - contentVersion: o pacote de dados (base de clubes/jogadores) contra o
 *   qual o save foi criado. Save antigo continua válido com o conteúdo
 *   gravado e nunca é forçado ao pacote novo; pacote novo vale para
 *   carreira nova, e migrar um save é comando explícito validado
 *   ([com.kaiser.promanager.core.data.SaveContentCompatibility]). Save de
 *   conteúdo mais novo que o pacote instalado é recusado, nunca lido pela
 *   metade.
 * - engineVersion: a semântica da simulação. Mudança de semântica é passo
 *   de migração explícito e testado, não efeito colateral.
 * - rngVersion: o algoritmo/derivação do RNG ([DeterministicRng.RNG_VERSION]).
 *
 * Decode NUNCA lança exceção por entrada ruim e nunca devolve estado
 * parcial: ou [SaveDecodeResult.Success] com a carreira inteira (e o mundo,
 * quando o save o contém), ou [SaveDecodeResult.Failure] com erro tipado
 * ([SaveError]). Quem chama mostra o erro e mantém o save anterior
 * intacto — nunca crash, nunca tela preta, nunca sobrescrever save bom com
 * leitura ruim. Chave desconhecida (cabeçalho ou payload) é erro, não algo
 * para ignorar em silêncio: formato novo exige schemaVersion novo.
 *
 * Migrações reais incluídas:
 * - schema v0 -> atual. O v0 (formato do protótipo) não tinha moral/forma
 *   do jogador, não tinha confiança da diretoria do clube e gravava só a
 *   seed do RNG (sem estado dos streams). A migração preenche
 *   moral/forma/confiança com o neutro 50 e reconstrói o RNG da seed
 *   (streams derivam deterministicamente na primeira abertura).
 * - schema v1 -> atual. O v1 gravava só a carreira; do v2 em diante pode
 *   gravar a carreira apenas (`save.kind=career`, via [encode]) ou o mundo
 *   completo (`save.kind=world`, via [encodeWorld]). Save v0/v1 decodifica
 *   com `world = null` e `migratedFromSchemaVersion` informado; quem chama
 *   decide como reconstruir o mundo a partir da carreira migrada.
 * - schema v2 -> v3. O v3 grava pessoas (fadiga, suspensão por
 *   competição, papel, promessa, familiaridade, empréstimo, listagens),
 *   finanças do clube, ledger financeiro único e mercado inteiro
 *   (negociações com histórico, parcelas e movimentações). Save v2 migra
 *   com esses campos no padrão neutro/vazio — nada é fabricado.
 * - schema v3 -> v4. O v4 grava treino, base, scout, atributos atuais,
 *   carga de desenvolvimento e bases de jogadores gerados. Save anterior
 *   migra com desenvolvimento vazio e atributos atuais nulos (iguais à
 *   base até a primeira progressão) — nenhuma fornada, plano, olheiro ou
 *   conhecimento é fabricado na migração.
 * - schema v4 -> v5. O v5 grava o estado de gestão inteiro
 *   ([com.kaiser.promanager.core.model.ManagementState]): diretorias com
 *   objetivos-contrato, histórico de confiança, entrevista, pressão,
 *   chaves de avaliação processadas e última saúde financeira vista;
 *   comissão técnica com sequências de ID/efeito e memória da CPU; caixa
 *   de entrada com decisões, opções, efeitos e chaves-fonte processadas;
 *   histórico do treinador (identidade, reputação, passagens, temporadas,
 *   prêmios, recordes, agregados e chaves de idempotência); mercado de
 *   treinadores (clubes, treinadores da CPU, propostas, emprego do usuário
 *   e marca de processamento); reputação dinâmica dos clubes, último dia
 *   de gestão processado e chaves de efeitos já aplicados. Save v0..v4
 *   migra com gestão vazia — nenhum objetivo, funcionário, mensagem ou
 *   histórico é fabricado; a inicialização acontece na progressão. Save
 *   v5 com a seção de gestão ausente ou truncada é erro tipado, nunca
 *   gestão vazia silenciosa.
 * - schema v6 -> v7. O v7 grava táticas/escalação por clube (formação,
 *   XI com instrução, banco, capitão, cobradores, delegado ao auxiliar).
 *   Save anterior migra sem táticas gravadas: o auxiliar monta na
 *   primeira necessidade, nenhuma escalação é fabricada na migração.
 * - schema v5 -> v6. O v6 grava avatar codificado e tema do treinador
 *   (`career.managerAvatar`/`career.managerThemeId`, `-` = ausente).
 *   Save anterior migra com os dois nulos — ausência declarada, nunca
 *   aparência ou tema inventados.
 * - schema v7 -> v8. O v8 grava aposentadoria/saída do mundo
 *   ([com.kaiser.promanager.core.model.RetirementState]): anúncios,
 *   arquivo de saídas, tempo de agente livre e chaves processadas.
 *   Save anterior migra vazio — ninguém é aposentado retroativamente e
 *   tempo sem clube anterior não é inventado.
 * - schema v8 -> v9. O v9 grava `player.<id>.moraleProgressMilli`, o
 *   resíduo fracionário da moral. Save anterior migra com resíduo zero,
 *   sem inventar fração.
 * - schema v9 -> v10. Só a camada compacta do payload (dicionário de
 *   IDs, delta de prefixo, hex em base64url): o payload lógico é
 *   idêntico ao v9, nenhuma informação de gameplay muda e save v9 (e
 *   anteriores) decodifica pelo caminho antigo; regravar já sai v10.
 *
 * O mundo completo ([SeasonWorldState]) grava: data atual, carreira
 * inteira (incl. RNG/streams), cada competição com fase, clubes, divisões,
 * fixtures e resultados completos (gols, cartões, pênaltis, xG, chutes,
 * chutes no alvo e posse), classificados ao playoff, campeões,
 * `endProcessed` e prêmio pago, memberships vigentes/seguintes/estaduais,
 * divisões da MLS, idades, políticas de prêmio, temporadas concluídas,
 * ledger de eventos completo, chaves processadas (incl. as sem evento no
 * ledger) e os anos de rollover/movimentação já processados — as travas de
 * "exatamente uma vez" sobrevivem ao save.
 *
 * A tabela de cada competição é dado DERIVADO, mas é gravada mesmo assim e
 * validada no decode contra o recálculo a partir dos resultados da fase de
 * pontos corridos (formato de desempate de [CompetitionDefinitions]):
 * divergência é erro tipado, nunca tabela silenciosamente diferente da que
 * os resultados produzem. Competição fora de [CompetitionDefinitions] não
 * tem formato conhecido para validar a tabela, então é recusada no encode
 * (erro de programação) e no decode (erro tipado); competição nova entra
 * com schemaVersion novo.
 *
 * Escrita atômica é conceitual aqui (core não faz IO): [planAtomicWrite]
 * devolve o plano — arquivo temporário, fsync, backup do anterior, rename
 * atômico, fsync do diretório — e a camada de dados executa. Rename dentro
 * do mesmo diretório é atômico no Android/Linux: ou o save novo existe
 * inteiro, ou o antigo continua lá.
 */

data class SaveVersions(
    val schemaVersion: Int,
    val contentVersion: Int,
    val engineVersion: Int,
    val rngVersion: Int,
)

/** Erro tipado de leitura de save. Entrada ruim vira isto, nunca exceção. */
sealed interface SaveError {
    /** Nem é um save (magic ausente/arquivo vazio). */
    object NotASave : SaveError

    /** Checksum não bate: arquivo corrompido ou adulterado. */
    data class CorruptedChecksum(val expected: String, val actual: String) : SaveError

    /** Versão mais nova (ou desconhecida) do que este app sabe ler. */
    data class UnsupportedVersion(
        val field: String,
        val found: Int,
        val supported: Int,
    ) : SaveError

    /** Linha/chave malformada, duplicada, desconhecida ou valor ilegível. */
    data class Malformed(val detail: String) : SaveError

    /** Campo obrigatório ausente. */
    data class MissingField(val field: String) : SaveError

    /** Valor legível, mas fora da faixa válida do domínio. */
    data class OutOfBounds(val field: String, val value: String) : SaveError
}

sealed interface SaveDecodeResult {
    data class Success(
        val state: CareerState,
        val versions: SaveVersions,
        /** Versão de schema de origem se houve migração; `null` se já era atual. */
        val migratedFromSchemaVersion: Int?,
        /**
         * Mundo completo, quando o save o contém (`save.kind=world`).
         * `null` em save antigo (v0/v1) ou de carreira apenas: a
         * carreira vem em [state] e o mundo precisa ser reconstruído por
         * quem chama — nunca inventado aqui.
         */
        val world: SeasonWorldState? = null,
    ) : SaveDecodeResult

    data class Failure(val error: SaveError) : SaveDecodeResult
}

/** Passos da escrita atômica, na ordem em que a camada de dados executa. */
enum class AtomicWriteStep {
    WRITE_TEMP_FILE,
    FSYNC_TEMP_FILE,
    ROTATE_CURRENT_TO_BACKUP,
    RENAME_TEMP_TO_FINAL,
    FSYNC_DIRECTORY,
}

/**
 * Plano de escrita atômica de um slot de save. O core monta; a camada de
 * dados (Android) executa os passos sobre os arquivos nomeados no plano; em
 * qualquer falha no meio, o save anterior (ou o backup) continua válido.
 */
data class AtomicWritePlan(
    val slotName: String,
    val tempFileName: String,
    val finalFileName: String,
    val backupFileName: String,
    val content: String,
    val checksum: String,
    val steps: List<AtomicWriteStep>,
)

object SaveCodec {
    const val CURRENT_SCHEMA_VERSION: Int = 10

    /**
     * Versão do pacote de dados embutido de fábrica. Não é teto de leitura:
     * quem carrega um pacote mais novo (janela, nova temporada, editor)
     * informa o teto em [decode] via `maxSupportedContentVersion`, e save
     * de conteúdo antigo continua válido com o conteúdo gravado — nunca é
     * forçado ao pacote novo. Save de conteúdo mais novo que o pacote
     * instalado continua recusado com erro tipado.
     */
    const val CURRENT_CONTENT_VERSION: Int = 1
    const val CURRENT_ENGINE_VERSION: Int = 5

    /** Schema mais antigo que ainda sabemos migrar. */
    const val OLDEST_SUPPORTED_SCHEMA_VERSION: Int = 0

    /**
     * Teto de entrada do decode: save importado é arquivo de fora e não
     * pode consumir memória sem limite antes da validação. Alinhado ao
     * teto do envelope de exportação (64 MiB); save legítimo fica muito
     * abaixo (portão de calibração: ≤25 MB).
     */
    const val MAX_SAVE_CHARS: Int = 64 * 1024 * 1024

    private const val MAGIC: String = "PM-SAVE"
    private const val KIND_CAREER: String = "career"
    private const val KIND_WORLD: String = "world"

    private val HEADER_KEYS: Set<String> = setOf(
        "schemaVersion", "contentVersion", "engineVersion", "rngVersion", "checksum",
    )

    // ---------------------------------------------------------------- encode

    /** Serializa só a carreira no formato v10 atual, de forma determinística. */
    fun encode(
        state: CareerState,
        contentVersion: Int = CURRENT_CONTENT_VERSION,
        engineVersion: Int = CURRENT_ENGINE_VERSION,
    ): String {
        val lines = LineSink(estimatedCapacity(state))
        lines += "save.kind=$KIND_CAREER"
        buildCareerLines(state, lines)
        return wrapPayload(compactPayload(lines.builder), contentVersion, engineVersion)
    }

    /**
     * Serializa o mundo completo (carreira + calendário + competições) no
     * formato v10 atual, de forma determinística. Competição sem definição
     * em [CompetitionDefinitions] é erro de programação e lança
     * [IllegalArgumentException] — sem formato conhecido não há tabela
     * derivada para gravar/validar.
     */
    fun encodeWorld(
        world: SeasonWorldState,
        contentVersion: Int = CURRENT_CONTENT_VERSION,
        engineVersion: Int = CURRENT_ENGINE_VERSION,
    ): String {
        val lines = LineSink(estimatedCapacity(world.career))
        lines += "save.kind=$KIND_WORLD"
        buildCareerLines(world.career, lines)
        buildWorldLines(world, lines)
        return wrapPayload(compactPayload(lines.builder), contentVersion, engineVersion)
    }

    private fun wrapPayload(payload: StringBuilder, contentVersion: Int, engineVersion: Int): String {
        require(contentVersion >= 1) { "encode: contentVersion < 1" }
        require(engineVersion >= 1) { "encode: engineVersion < 1" }
        // Cabeçalho inserido no próprio buffer do payload: sem segunda
        // cópia de dezenas de MB só para prefixar seis linhas.
        val header = buildString {
            appendLine(MAGIC)
            appendLine("schemaVersion=$CURRENT_SCHEMA_VERSION")
            appendLine("contentVersion=$contentVersion")
            appendLine("engineVersion=$engineVersion")
            appendLine("rngVersion=${DeterministicRng.RNG_VERSION}")
            appendLine("checksum=${checksumHex(payload)}")
        }
        payload.insert(0, header)
        return payload.toString()
    }

    /** Estimativa de tamanho do payload para o buffer não dobrar. */
    private fun estimatedCapacity(state: CareerState): Int {
        val estimate = 1_000_000L +
            state.players.size * 1_200L +
            state.financeLedger.size * 550L +
            state.development.scouting.knowledge.size * 900L +
            state.development.trainingReports.size * 4_500L +
            state.generatedPlayers.size * 600L
        return estimate.coerceIn(1_000_000L, 48_000_000L).toInt()
    }

    /**
     * Destino das linhas do payload sem reter uma lista de strings:
     * cada linha é escrita direto no buffer final. Mundo completo gera
     * centenas de milhares de linhas; a lista intermediária mais o
     * join duplicava o pico de memória do encode (OOM no CI).
     */
    private class LineSink(capacity: Int) {
        val builder: StringBuilder = StringBuilder(capacity)
        private var first: Boolean = true

        operator fun plusAssign(line: String) {
            if (!first) builder.append('\n')
            first = false
            builder.append(line)
        }
    }

    // ------------------------------------------------- payload compacto v10

    /** IDs por linha `ids.<n>=...` do dicionário v10. */
    private const val IDS_PER_LINE: Int = 100

    /** Segmento numérico de chave com este tamanho ou mais vira dicionário. */
    private const val MIN_DICTIONARY_ID_DIGITS: Int = 9

    /** Teto de IDs do dicionário na leitura (legítimo: milhares). */
    private const val MAX_DICTIONARY_IDS: Int = 100_000

    /** Tokens por linha `tok.<n>=...` do dicionário v10. */
    private const val TOKENS_PER_LINE: Int = 50

    /** Teto de tokens frequentes do dicionário (maior economia primeiro). */
    private const val MAX_DICTIONARY_TOKENS: Int = 512

    /** Token só entra no dicionário com este tamanho e ocorrências. */
    private const val MIN_TOKEN_LENGTH: Int = 6
    private const val MIN_TOKEN_OCCURRENCES: Int = 8

    /**
     * Teto do payload lógico expandido na leitura v10: a expansão é
     * limitada por construção, mas arquivo de fora não pode virar
     * centenas de MB em memória antes da validação.
     */
    private const val MAX_EXPANDED_CHARS: Int = 128 * 1024 * 1024

    private fun isLongNumericId(segment: String): Boolean =
        segment.length >= MIN_DICTIONARY_ID_DIGITS &&
            segment.all { it in '0'..'9' }

    /**
     * Dicionários determinísticos do v10 numa varredura só: IDs longos
     * das chaves (ordem numérica crescente) e tokens frequentes —
     * segmento de chave que sobrevive ao delta de prefixo e token de
     * valor (delimitado por `,;:+`), com [MIN_TOKEN_LENGTH]+ caracteres
     * e [MIN_TOKEN_OCCURRENCES]+ ocorrências gravadas, ordenados pela
     * economia estimada (desempate pelo próprio token) e cortados em
     * [MAX_DICTIONARY_TOKENS]. ID longo não entra no dicionário de
     * tokens (já tem o dele).
     */
    private fun buildDictionaries(
        logicalLines: Sequence<String>,
    ): Pair<List<String>, List<String>> {
        val ids = HashSet<String>()
        val counts = HashMap<String, Int>()
        fun count(token: String) {
            if (token.length < MIN_TOKEN_LENGTH || isLongNumericId(token)) return
            for (ch in token) {
                if (ch == '@' || ch == '#' || ch == '!' || ch == '=' ||
                    ch == ' ' || ch == '\t'
                ) {
                    return
                }
            }
            counts[token] = (counts[token] ?: 0) + 1
        }
        var previousSegments: Array<String?> = arrayOfNulls(8)
        var previousSize = 0
        var segments: Array<String?> = arrayOfNulls(8)
        for (line in logicalLines) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            var segmentCount = 0
            var segmentStart = 0
            for (i in 0..eq) {
                if (i == eq || line[i] == '.') {
                    if (segmentCount == segments.size) {
                        segments = segments.copyOf(segments.size * 2)
                    }
                    segments[segmentCount++] = line.substring(segmentStart, i)
                    segmentStart = i + 1
                }
            }
            for (i in 0 until segmentCount) {
                val segment = segments[i]!!
                if (isLongNumericId(segment)) ids += segment
            }
            var common = 0
            while (common < previousSize &&
                common < segmentCount &&
                previousSegments[common] == segments[common]
            ) {
                common++
            }
            // Só conta segmento que o delta realmente grava.
            for (i in common until segmentCount) count(segments[i]!!)
            val swap = previousSegments
            previousSegments = segments
            previousSize = segmentCount
            segments = swap
            var tokenStart = eq + 1
            for (i in eq + 1..line.length) {
                if (i == line.length || line[i] in ",;:+" ) {
                    // Token curto nem vira substring: a maioria é número.
                    if (i - tokenStart >= MIN_TOKEN_LENGTH) {
                        count(line.substring(tokenStart, i))
                    }
                    tokenStart = i + 1
                }
            }
        }
        val tokens = counts.entries
            .filter { it.value >= MIN_TOKEN_OCCURRENCES }
            .map { (token, occurrences) ->
                // Economia bruta menos o custo de gravar o token uma vez;
                // código `@<índice>` estimado em 4 caracteres.
                val savings = (token.length - 4) * occurrences - (token.length + 1)
                Triple(savings, token, occurrences)
            }
            .filter { it.first > 0 }
            .sortedWith(
                compareByDescending<Triple<Int, String, Int>> { it.first }
                    .thenBy { it.second },
            )
            .take(MAX_DICTIONARY_TOKENS)
            .map { it.second }
        val sortedIds = ids.sortedWith(
            compareBy<String> { it.length }.thenBy { it },
        )
        return sortedIds to tokens
    }

    /**
     * Compacta o payload lógico (buffer de linhas chave=valor) para o
     * payload gravado v10, varrendo o buffer linha a linha sem reter a
     * lista de linhas (pico de memória do encode, ver [LineSink]).
     */
    private fun compactPayload(logical: CharSequence): StringBuilder {
        fun lines(): Sequence<String> = sequence {
            var start = 0
            while (start < logical.length) {
                var end = start
                while (end < logical.length && logical[end] != '\n') end++
                yield(logical.substring(start, end))
                start = end + 1
            }
        }
        val (ids, tokens) = buildDictionaries(lines())
        val stored = StringBuilder(logical.length / 3 + 1024)
        appendDictionaryLines(ids, tokens, stored)
        val compactor = PayloadCompactor(ids, tokens)
        var first = stored.isEmpty()
        for (line in lines()) {
            if (!first) stored.append('\n')
            first = false
            stored.append(compactor.compactLine(line))
        }
        return stored
    }

    private fun appendDictionaryLines(
        ids: List<String>,
        tokens: List<String>,
        stored: StringBuilder,
    ) {
        fun appendChunks(prefix: String, entries: List<String>, perLine: Int) {
            var chunkIndex = 0
            var from = 0
            while (from < entries.size) {
                if (stored.isNotEmpty()) stored.append('\n')
                val to = minOf(from + perLine, entries.size)
                stored.append(prefix).append(chunkIndex).append('=')
                for (i in from until to) {
                    if (i > from) stored.append(',')
                    stored.append(entries[i])
                }
                chunkIndex++
                from = to
            }
        }
        appendChunks("ids.", ids, IDS_PER_LINE)
        appendChunks("tok.", tokens, TOKENS_PER_LINE)
    }

    /** Compacta linhas lógicas (testes de adulteração/migração). */
    internal fun compactLogicalPayload(logicalLines: List<String>): List<String> {
        val (ids, tokens) = buildDictionaries(logicalLines.asSequence())
        val stored = mutableListOf<String>()
        val dictionary = StringBuilder()
        appendDictionaryLines(ids, tokens, dictionary)
        if (dictionary.isNotEmpty()) stored += dictionary.toString().split('\n')
        val compactor = PayloadCompactor(ids, tokens)
        for (line in logicalLines) stored += compactor.compactLine(line)
        return stored
    }

    /**
     * Expande o payload gravado v10 de volta às linhas lógicas chave=valor
     * (testes de adulteração/migração). Entrada inválida lança a falha
     * interna de decode; o [decode] usa o mesmo expansor e a converte
     * para erro tipado.
     */
    internal fun expandCompactPayload(storedLines: List<String>): List<String> {
        val (ids, tokens, firstPayloadLine) = readDictionaries(storedLines)
        val expander = PayloadExpander(ids, tokens)
        val logical = mutableListOf<String>()
        var expandedChars = 0L
        for (i in firstPayloadLine until storedLines.size) {
            val (key, value) = expander.expandLine(storedLines[i])
            expandedChars += key.length + value.length + 1L
            if (expandedChars > MAX_EXPANDED_CHARS) {
                fail(SaveError.Malformed("payload expandido acima do teto"))
            }
            logical += "$key=$value"
        }
        return logical
    }

    /**
     * Lê os dicionários do início do payload v10 (`ids.<n>=...` e depois
     * `tok.<n>=...`) e devolve IDs, tokens e o índice da primeira linha
     * de payload. Dicionário malformado, fora de ordem, duplicado ou
     * grande demais é erro tipado.
     */
    private fun readDictionaries(
        storedLines: List<String>,
    ): Triple<List<String>, List<String>, Int> {
        var index = 0
        fun readChunks(
            prefix: String,
            perLine: Int,
            maxEntries: Int,
            validate: (String) -> Boolean,
            kind: String,
        ): List<String> {
            val entries = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            var chunkIndex = 0
            while (index < storedLines.size) {
                val line = storedLines[index]
                if (!line.startsWith(prefix)) break
                val eq = line.indexOf('=')
                if (eq <= 0) {
                    fail(SaveError.Malformed("linha de dicionário sem '=': '$line'"))
                }
                val chunk = line.substring(prefix.length, eq).toIntOrNull()
                    ?: fail(
                        SaveError.Malformed(
                            "dicionário v10: índice ilegível em '$line'",
                        ),
                    )
                if (chunk != chunkIndex) {
                    fail(
                        SaveError.Malformed(
                            "dicionário v10: chunk $prefix$chunk fora de ordem",
                        ),
                    )
                }
                val chunkEntries = line.substring(eq + 1).split(',')
                if (chunkEntries.size > perLine) {
                    fail(
                        SaveError.Malformed(
                            "dicionário v10: chunk $prefix$chunk com " +
                                "${chunkEntries.size} entradas",
                        ),
                    )
                }
                for (entry in chunkEntries) {
                    if (!validate(entry)) {
                        fail(
                            SaveError.Malformed(
                                "dicionário v10: $kind inválido '$entry'",
                            ),
                        )
                    }
                    if (!seen.add(entry)) {
                        fail(
                            SaveError.Malformed(
                                "dicionário v10: $kind duplicado '$entry'",
                            ),
                        )
                    }
                    entries += entry
                }
                if (entries.size > maxEntries) {
                    fail(SaveError.Malformed("dicionário v10 acima do teto"))
                }
                chunkIndex++
                index++
            }
            return entries
        }
        val ids = readChunks("ids.", IDS_PER_LINE, MAX_DICTIONARY_IDS, { entry ->
            isLongNumericId(entry) && entry.length <= 19
        }, "ID")
        val tokens = readChunks(
            "tok.", TOKENS_PER_LINE, MAX_DICTIONARY_TOKENS, { entry ->
                entry.length >= MIN_TOKEN_LENGTH &&
                    entry.none { it in ",;:+@#!= \t" }
            }, "token",
        )
        return Triple(ids, tokens, index)
    }

    /** Estado da compactação linha a linha (prefixo da chave anterior). */
    private class PayloadCompactor(ids: List<String>, tokens: List<String>) {
        private val indexById: Map<String, Int> =
            ids.withIndex().associate { (index, id) -> id to index }
        private val indexByToken: Map<String, Int> =
            tokens.withIndex().associate { (index, token) -> token to index }
        private var previousSegments: Array<String?> = arrayOfNulls(8)
        private var previousSize: Int = 0
        private var segments: Array<String?> = arrayOfNulls(8)

        fun compactLine(line: String): String {
            for (ch in line) {
                require(ch != '#' && ch != '!' && ch != '@') {
                    "payload lógico com marcador reservado do v10: '$line'"
                }
            }
            val eq = line.indexOf('=')
            require(eq > 0) { "payload lógico sem '=': '$line'" }
            var segmentCount = 0
            var segmentStart = 0
            for (i in 0..eq) {
                if (i == eq || line[i] == '.') {
                    val segment = line.substring(segmentStart, i)
                    require(
                        segment.isNotEmpty() && segment.all {
                            it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9'
                        },
                    ) {
                        "segmento de chave fora do formato v10: '$segment' em '$line'"
                    }
                    if (segmentCount == segments.size) {
                        segments = segments.copyOf(segments.size * 2)
                    }
                    segments[segmentCount++] = indexById[segment]?.let { "#$it" }
                        ?: indexByToken[segment]?.let { "@$it" }
                        ?: segment
                    segmentStart = i + 1
                }
            }
            var common = 0
            while (common < previousSize &&
                common < segmentCount &&
                previousSegments[common] == segments[common]
            ) {
                common++
            }
            var fullKeyLength = segmentCount - 1
            for (i in 0 until segmentCount) fullKeyLength += segments[i]!!.length
            // Comprimento do delta sem materializá-lo para comparar.
            var deltaLength = -1
            if (common > 0) {
                deltaLength = common.toString().length + 1
                for (i in common until segmentCount) {
                    if (i > common) deltaLength++
                    deltaLength += segments[i]!!.length
                }
            }
            val out = StringBuilder(line.length)
            if (deltaLength >= 0 && deltaLength < fullKeyLength) {
                out.append(common).append(':')
                for (i in common until segmentCount) {
                    if (i > common) out.append('.')
                    out.append(segments[i])
                }
            } else {
                for (i in 0 until segmentCount) {
                    if (i > 0) out.append('.')
                    out.append(segments[i])
                }
            }
            val swap = previousSegments
            previousSegments = segments
            previousSize = segmentCount
            segments = swap
            out.append('=')
            appendCompactValue(line, eq + 1, out)
            return out.toString()
        }

        private fun appendCompactValue(line: String, start: Int, out: StringBuilder) {
            var tokenStart = start
            for (i in start..line.length) {
                if (i == line.length || line[i] in ",;:+") {
                    val token = line.substring(tokenStart, i)
                    val tokenIndex = indexByToken[token]
                    val idIndex = if (tokenIndex == null) indexById[token] else null
                    when {
                        tokenIndex != null -> out.append('@').append(tokenIndex)
                        idIndex != null -> out.append('#').append(idIndex)
                        isHexTextToken(token) -> out.append('!')
                            .append(base64UrlEncode(hexToBytes(token)))
                        else -> out.append(line, tokenStart, i)
                    }
                    if (i < line.length) out.append(line[i])
                    tokenStart = i + 1
                }
            }
        }
    }

    /** Estado da expansão linha a linha (prefixo da chave anterior). */
    private class PayloadExpander(
        private val ids: List<String>,
        private val tokens: List<String>,
    ) {
        private var previousSegments: Array<String?> = arrayOfNulls(8)
        private var previousSize: Int = 0
        private var segments: Array<String?> = arrayOfNulls(8)

        /** Expande uma linha gravada para (chave lógica, valor lógico). */
        fun expandLine(line: String): Pair<String, String> {
            val eq = line.indexOf('=')
            if (eq <= 0) fail(SaveError.Malformed("linha de payload sem '=': '$line'"))
            var colon = -1
            for (i in 0 until eq) {
                if (line[i] == ':') {
                    colon = i
                    break
                }
            }
            var segmentCount = 0
            val isDelta = colon > 0 && (0 until colon).all { line[it] in '0'..'9' }
            if (isDelta) {
                var common = 0L
                for (i in 0 until colon) {
                    common = common * 10 + (line[i] - '0')
                    if (common > Int.MAX_VALUE) {
                        fail(SaveError.Malformed("delta de prefixo ilegível: '$line'"))
                    }
                }
                if (common < 1 || common > previousSize) {
                    fail(
                        SaveError.Malformed(
                            "delta de prefixo $common sem chave anterior compatível: '$line'",
                        ),
                    )
                }
                ensureCapacity(common.toInt())
                for (i in 0 until common.toInt()) {
                    segments[segmentCount++] = previousSegments[i]
                }
                if (colon + 1 < eq) {
                    segmentCount = collectSegments(line, colon + 1, eq, segmentCount)
                }
            } else {
                segmentCount = collectSegments(line, 0, eq, 0)
            }
            for (i in 0 until segmentCount) {
                if (segments[i]!!.isEmpty()) {
                    fail(SaveError.Malformed("chave de payload malformada: '$line'"))
                }
            }
            val key = StringBuilder(eq + 24)
            for (i in 0 until segmentCount) {
                if (i > 0) key.append('.')
                val segment = segments[i]!!
                when (segment[0]) {
                    '#' -> key.append(ids[dictionaryIndex(segment, ids, line)])
                    '@' -> key.append(tokens[dictionaryIndex(segment, tokens, line)])
                    else -> {
                        for (ch in segment) {
                            if (ch !in 'a'..'z' && ch !in 'A'..'Z' && ch !in '0'..'9') {
                                fail(
                                    SaveError.Malformed(
                                        "segmento de chave inválido em '$line'",
                                    ),
                                )
                            }
                        }
                        key.append(segment)
                    }
                }
            }
            val swap = previousSegments
            previousSegments = segments
            previousSize = segmentCount
            segments = swap
            return key.toString() to expandValue(line, eq + 1)
        }

        private fun ensureCapacity(needed: Int) {
            if (needed > segments.size) {
                var size = segments.size
                while (size < needed) size *= 2
                segments = segments.copyOf(size)
            }
        }

        /** Segmentos de `line[start until end]` separados por '.', como split. */
        private fun collectSegments(
            line: String,
            start: Int,
            end: Int,
            initialCount: Int,
        ): Int {
            var count = initialCount
            var segmentStart = start
            for (i in start..end) {
                if (i == end || line[i] == '.') {
                    ensureCapacity(count + 1)
                    segments[count++] = line.substring(segmentStart, i)
                    segmentStart = i + 1
                }
            }
            return count
        }

        /**
         * Índice de um segmento `#n`/`@n` canônico (sem zero à esquerda,
         * sem sinal, dentro do dicionário) — mesmo aceite da conferência
         * anterior via toIntOrNull + remontagem do token.
         */
        private fun dictionaryIndex(
            segment: String,
            dictionary: List<String>,
            line: String,
        ): Int {
            val index = parseDictionaryIndex(segment, 1, segment.length, dictionary)
            if (index < 0) {
                fail(
                    SaveError.Malformed(
                        "token de dicionário inválido '$segment' em '$line'",
                    ),
                )
            }
            return index
        }

        /** Índice canônico em `text[start until end]`, ou -1 se inválido. */
        private fun parseDictionaryIndex(
            text: String,
            start: Int,
            end: Int,
            dictionary: List<String>,
        ): Int {
            if (end - start < 1) return -1
            if (end - start > 1 && text[start] == '0') return -1
            var value = 0
            for (i in start until end) {
                val ch = text[i]
                if (ch !in '0'..'9') return -1
                value = value * 10 + (ch - '0')
                if (value > dictionary.size) return -1
            }
            return if (value < dictionary.size) value else -1
        }

        private fun expandValue(line: String, start: Int): String {
            var hasMarker = false
            for (i in start until line.length) {
                val ch = line[i]
                if (ch == '#' || ch == '!' || ch == '@') {
                    hasMarker = true
                    break
                }
            }
            if (!hasMarker) return line.substring(start)
            val out = StringBuilder(line.length - start + 16)
            var tokenStart = start
            for (i in start..line.length) {
                if (i == line.length || line[i] in ",;:+") {
                    appendExpandedToken(out, line, tokenStart, i)
                    if (i < line.length) out.append(line[i])
                    tokenStart = i + 1
                }
            }
            return out.toString()
        }

        private fun appendExpandedToken(
            out: StringBuilder,
            line: String,
            tokenStart: Int,
            tokenEnd: Int,
        ) {
            if (tokenStart == tokenEnd) return
            when (line[tokenStart]) {
                '#', '@' -> {
                    val dictionary = if (line[tokenStart] == '#') ids else tokens
                    val index = parseDictionaryIndex(
                        line, tokenStart + 1, tokenEnd, dictionary,
                    )
                    if (index < 0) {
                        val token = line.substring(tokenStart, tokenEnd)
                        fail(
                            SaveError.Malformed(
                                "token de dicionário inválido '$token' em '$line'",
                            ),
                        )
                    }
                    out.append(dictionary[index])
                }
                '!' -> {
                    val token = line.substring(tokenStart, tokenEnd)
                    val encoded = token.substring(1)
                    val bytes = base64UrlDecode(encoded)
                        ?: fail(
                            SaveError.Malformed(
                                "token base64 inválido '$token' em '$line'",
                            ),
                        )
                    // Canônico: sem padding nem bits sobrando aceitos em
                    // silêncio (equivalente a regravar e comparar).
                    if (!isCanonicalBase64Url(encoded)) {
                        fail(
                            SaveError.Malformed(
                                "token base64 não canônico '$token' em '$line'",
                            ),
                        )
                    }
                    out.append(bytesToHex(bytes))
                }
                else -> {
                    for (i in tokenStart until tokenEnd) {
                        val ch = line[i]
                        if (ch == '#' || ch == '!' || ch == '@') {
                            fail(
                                SaveError.Malformed(
                                    "marcador v10 fora de token em '$line'",
                                ),
                            )
                        }
                    }
                    out.append(line, tokenStart, tokenEnd)
                }
            }
        }
    }

    /** Token de texto hex do payload lógico (8+ hex, alguma letra a-f). */
    private fun isHexTextToken(token: String): Boolean =
        token.length >= 8 && token.length % 2 == 0 &&
            token.all { it in '0'..'9' || it in 'a'..'f' } &&
            token.any { it in 'a'..'f' }

    private const val HEX_DIGITS: String = "0123456789abcdef"

    private fun hexValue(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }

    private fun hexToBytes(hex: String): ByteArray {
        val bytes = ByteArray(hex.length / 2)
        var i = 0
        while (i < hex.length) {
            bytes[i / 2] = (hexValue(hex[i]) * 16 + hexValue(hex[i + 1])).toByte()
            i += 2
        }
        return bytes
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            out.append(HEX_DIGITS[value shr 4])
            out.append(HEX_DIGITS[value and 0x0F])
        }
        return out.toString()
    }

    private const val BASE64_URL_ALPHABET: String =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val BASE64_URL_VALUES: IntArray = IntArray(128) { -1 }.also { values ->
        for (i in BASE64_URL_ALPHABET.indices) {
            values[BASE64_URL_ALPHABET[i].code] = i
        }
    }

    /** Base64url sem padding, determinístico, sem dependência externa. */
    private fun base64UrlEncode(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i + 3 <= bytes.size) {
            val n = (bytes[i].toInt() and 0xFF shl 16) or
                (bytes[i + 1].toInt() and 0xFF shl 8) or
                (bytes[i + 2].toInt() and 0xFF)
            out.append(BASE64_URL_ALPHABET[n shr 18 and 63])
            out.append(BASE64_URL_ALPHABET[n shr 12 and 63])
            out.append(BASE64_URL_ALPHABET[n shr 6 and 63])
            out.append(BASE64_URL_ALPHABET[n and 63])
            i += 3
        }
        when (bytes.size - i) {
            1 -> {
                val n = bytes[i].toInt() and 0xFF shl 16
                out.append(BASE64_URL_ALPHABET[n shr 18 and 63])
                out.append(BASE64_URL_ALPHABET[n shr 12 and 63])
            }
            2 -> {
                val n = (bytes[i].toInt() and 0xFF shl 16) or
                    (bytes[i + 1].toInt() and 0xFF shl 8)
                out.append(BASE64_URL_ALPHABET[n shr 18 and 63])
                out.append(BASE64_URL_ALPHABET[n shr 12 and 63])
                out.append(BASE64_URL_ALPHABET[n shr 6 and 63])
            }
        }
        return out.toString()
    }

    /** Decodifica base64url sem padding; `null` se malformado. */
    private fun base64UrlDecode(text: String): ByteArray? {
        if (text.isEmpty() || text.length % 4 == 1) return null
        val out = ByteArray(text.length * 6 / 8)
        var buffer = 0
        var bits = 0
        var pos = 0
        for (ch in text) {
            val code = ch.code
            val value = if (code < 128) BASE64_URL_VALUES[code] else -1
            if (value < 0) return null
            buffer = buffer shl 6 or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[pos++] = (buffer shr bits and 0xFF).toByte()
            }
        }
        return out
    }

    /**
     * Forma canônica do base64url sem padding: os bits que sobram no
     * último caractere são zero. Equivale a decodificar, regravar com
     * [base64UrlEncode] e comparar, sem materializar a regravação.
     */
    private fun isCanonicalBase64Url(text: String): Boolean {
        val remainder = text.length % 4
        if (remainder == 0) return true
        val lastValue = BASE64_URL_VALUES[text[text.length - 1].code]
        return if (remainder == 2) {
            lastValue and 0x0F == 0
        } else {
            lastValue and 0x03 == 0
        }
    }

    private fun buildCareerLines(state: CareerState, lines: LineSink) {
        lines += "career.id=${encodeText(state.careerId)}"
        lines += "career.managerName=${encodeText(state.managerName)}"
        lines += "career.managerAvatar=${state.managerAvatar?.let { encodeText(it) } ?: "-"}"
        lines += "career.managerThemeId=${state.managerThemeId?.let { encodeText(it) } ?: "-"}"
        lines += "career.currentClubId=${state.currentClubId?.value ?: -1L}"
        lines += "career.seasonYear=${state.seasonYear}"
        lines += "career.currentDayIndex=${state.currentDayIndex}"

        lines += "rng.seed=${state.rng.seed}"
        for (name in state.rng.streams.keys.sorted()) {
            val streamState = state.rng.streams.getValue(name)
            lines += "rng.stream.${encodeText(name)}=${streamState.joinToString(",")}"
        }

        val players = state.players.values.sortedBy { it.playerId.value }
        lines += "player.count=${players.size}"
        for (player in players) {
            val prefix = "player.${player.playerId.value}"
            lines += "$prefix.clubId=${player.clubId?.value ?: -1L}"
            lines += "$prefix.currentOverall=${player.currentOverall}"
            lines += "$prefix.currentPotential=${player.currentPotential}"
            lines += "$prefix.fitness=${player.fitness}"
            lines += "$prefix.morale=${player.morale}"
            lines += "$prefix.moraleProgressMilli=${player.moraleProgressMilli}"
            lines += "$prefix.form=${player.form}"
            lines += "$prefix.injuryType=${player.injury?.let { encodeText(it.type) } ?: "-"}"
            lines += "$prefix.injuryWeeks=${player.injury?.weeksRemaining ?: 0}"
            lines += "$prefix.injuryDays=${player.injury?.daysRemaining ?: 0}"
            lines += "$prefix.injuryCause=" +
                (player.injury?.cause?.takeIf { it.isNotEmpty() }
                    ?.let { encodeText(it) } ?: "-")
            lines += "$prefix.injuryOccurredEpochDay=" +
                (player.injury?.occurredEpochDay ?: -1L)
            lines += "$prefix.contractUntil=${player.contract?.untilSeasonYear ?: -1}"
            lines += "$prefix.contractWage=${player.contract?.weeklyWageEur ?: 0L}"
            lines += "$prefix.releaseClause=${player.contract?.releaseClauseEur ?: -1L}"
            lines += "$prefix.sellOnPercent=${player.contract?.sellOnPercent ?: 0}"
            lines += "$prefix.sellOnClubId=${player.contract?.sellOnClubId?.value ?: -1L}"
            val s = player.stats
            lines += "$prefix.stats=" +
                "${s.appearances},${s.starts},${s.goals},${s.assists}," +
                "${s.minutesPlayed},${s.yellowCards},${s.redCards}," +
                "${s.cleanSheets},${s.ratingMilliTotal},${s.ratedAppearances}"
            lines += "$prefix.accumulatedFatigue=${player.accumulatedFatigue}"
            lines += "$prefix.squadRole=${player.squadRole.name}"
            lines += "$prefix.promisedMinutes=${player.promisedMinutesPerMatch ?: -1}"
            lines += "$prefix.promiseDebtMinutes=${player.promiseDebtMinutes}"
            lines += "$prefix.tacticalFamiliarity=${player.tacticalFamiliarity}"
            lines += "$prefix.transferListed=${if (player.transferListed) 1 else 0}"
            lines += "$prefix.loanListed=${if (player.loanListed) 1 else 0}"
            lines += "$prefix.currentAttributes=" +
                (player.currentAttributes?.let { attributesCsv(it) } ?: "-")
            lines += "$prefix.acuteLoadMilli=${player.acuteLoadMilli}"
            lines += "$prefix.chronicLoadMilli=${player.chronicLoadMilli}"
            lines += "$prefix.developmentProgressMilli=${player.developmentProgressMilli}"
            lines += "$prefix.lastTrainingEpochDay=${player.lastTrainingEpochDay}"
            lines += "$prefix.loan=" + (player.loan?.let { loan ->
                listOf(
                    loan.parentClubId.value,
                    loan.untilSeasonYear,
                    loan.wageSharePercent,
                    loan.loanFeeEur,
                    loan.buyOptionEur ?: -1L,
                    loan.buyObligationMinutes ?: -1,
                    if (loan.recallAllowed) 1 else 0,
                ).joinToString(",")
            } ?: "-")
            val suspensions = player.suspensions
            lines += "$prefix.suspension.count=${suspensions.size}"
            for ((index, suspension) in suspensions.withIndex()) {
                lines += "$prefix.suspension.$index=" +
                    "${suspension.competitionId.value}," +
                    "${suspension.matchesRemaining}," +
                    "${suspension.accumulatedYellowCards}," +
                    encodeText(suspension.reason)
            }
        }

        val clubs = state.clubs.values.sortedBy { it.clubId.value }
        lines += "club.count=${clubs.size}"
        for (club in clubs) {
            val prefix = "club.${club.clubId.value}"
            lines += "$prefix.balanceEur=${club.balanceEur}"
            lines += "$prefix.morale=${club.morale}"
            lines += "$prefix.boardConfidence=${club.boardConfidence}"
            lines += "$prefix.tacticalPresetId=${encodeText(club.tacticalPresetId)}"
            lines += "$prefix.cohesion=${club.cohesion}"
            val familiarity = club.presetFamiliarity.entries.sortedBy { it.key }
            lines += "$prefix.presetFamiliarity.count=${familiarity.size}"
            for ((index, entry) in familiarity.withIndex()) {
                lines += "$prefix.presetFamiliarity.$index=" +
                    "${encodeText(entry.key)},${entry.value}"
            }
            lines += "$prefix.lastStartingXi=" +
                club.lastStartingXi.joinToString(",") { it.value.toString() }
            val f = club.finance
            lines += "$prefix.finance=" + listOf(
                f.transferBudgetEur,
                f.wageBudgetWeeklyEur,
                f.sponsorWeeklyIncomeEur,
                f.ticketPriceEur,
                f.operatingCostWeeklyEur,
                f.seasonTransferSpendEur,
                f.seasonTransferIncomeEur,
                f.lastBoardInjectionSeasonYear,
            ).joinToString(",")
            lines += "$prefix.financialHealth=${f.health.name}"
        }

        buildTacticsLines(state, lines)
        buildMarketLines(state, lines)
        buildFinanceLedgerLines(state, lines)
        buildDevelopmentLines(state, lines)
        buildManagementLines(state, lines)
        buildRetirementLines(state, lines)
    }

    private fun statsCsv(stats: SeasonStats): String = listOf(
        stats.appearances, stats.starts, stats.goals, stats.assists,
        stats.minutesPlayed, stats.yellowCards, stats.redCards,
        stats.cleanSheets, stats.ratingMilliTotal, stats.ratedAppearances,
    ).joinToString(",")

    private fun buildRetirementLines(state: CareerState, lines: LineSink) {
        val retirement = state.retirement
        val announcements = retirement.announcements.values
            .sortedBy { it.playerId.value }
        lines += "retirement.announcement.count=${announcements.size}"
        for ((index, announcement) in announcements.withIndex()) {
            val prefix = "retirement.announcement.$index"
            lines += "$prefix.playerId=${announcement.playerId.value}"
            lines += "$prefix.clubId=${announcement.clubId?.value ?: -1L}"
            lines += "$prefix.announcedEpochDay=${announcement.announcedEpochDay}"
            lines += "$prefix.effectiveSeasonYear=${announcement.effectiveSeasonYear}"
            lines += "$prefix.probabilityMilli=${announcement.probabilityMilli}"
            lines += "$prefix.reason=${encodeText(announcement.reason)}"
        }
        lines += "retirement.exit.count=${retirement.exits.size}"
        for ((index, exit) in retirement.exits.withIndex()) {
            val prefix = "retirement.exit.$index"
            lines += "$prefix.playerId=${exit.playerId.value}"
            lines += "$prefix.playerName=${encodeText(exit.playerName)}"
            lines += "$prefix.lastClubId=${exit.lastClubId?.value ?: -1L}"
            lines += "$prefix.age=${exit.age}"
            lines += "$prefix.overall=${exit.overall}"
            lines += "$prefix.reason=${exit.reason.name}"
            lines += "$prefix.exitEpochDay=${exit.exitEpochDay}"
            lines += "$prefix.seasonYear=${exit.seasonYear}"
            lines += "$prefix.finalSeasonStats=${statsCsv(exit.finalSeasonStats)}"
            lines += "$prefix.professionalMinutes=${exit.professionalMinutes}"
        }
        val freeAgents = retirement.freeAgentSinceEpochDay.entries
            .sortedBy { it.key.value }
        lines += "retirement.freeAgentSince.count=${freeAgents.size}"
        for ((index, entry) in freeAgents.withIndex()) {
            lines += "retirement.freeAgentSince.$index=" +
                "${entry.key.value},${entry.value}"
        }
        val announcementKeys = retirement.processedAnnouncementKeys.sorted()
        lines += "retirement.processedAnnouncementKey.count=${announcementKeys.size}"
        for ((index, key) in announcementKeys.withIndex()) {
            lines += "retirement.processedAnnouncementKey.$index=${encodeText(key)}"
        }
        val exitKeys = retirement.processedExitKeys.sorted()
        lines += "retirement.processedExitKey.count=${exitKeys.size}"
        for ((index, key) in exitKeys.withIndex()) {
            lines += "retirement.processedExitKey.$index=${encodeText(key)}"
        }
    }

    private fun termsCsv(terms: NegotiationTerms): String = listOf(
        terms.feeEur,
        terms.upfrontEur,
        terms.installmentCount,
        terms.installmentEur,
        terms.installmentIntervalMonths,
        terms.weeklyWageEur,
        terms.contractYears,
        terms.signingBonusEur,
        terms.releaseClauseEur ?: -1L,
        terms.sellOnPercent,
        terms.loanWageSharePercent,
        terms.loanBuyOptionEur ?: -1L,
        terms.loanBuyObligationMinutes ?: -1,
        if (terms.loanRecallAllowed) 1 else 0,
    ).joinToString(",")


    private fun buildTacticsLines(state: CareerState, lines: LineSink) {
        val tactics = state.tactics.entries.sortedBy { it.key.value }
        lines += "tactics.count=${tactics.size}"
        for ((clubId, clubTactics) in tactics) {
            val prefix = "tactics.${clubId.value}"
            lines += "$prefix.formation=${clubTactics.formation.name}"
            lines += "$prefix.assistantManaged=" +
                if (clubTactics.assistantManaged) "1" else "0"
            lines += "$prefix.captainId=${clubTactics.captainId?.value ?: -1L}"
            lines += "$prefix.starters=" + clubTactics.starters.joinToString(";") {
                "${it.position.name},${it.playerId.value},${it.instruction.name}"
            }
            lines += "$prefix.bench=" +
                clubTactics.bench.joinToString(",") { it.value.toString() }
            lines += "$prefix.takers=" + clubTactics.setPieceTakers.entries
                .sortedBy { it.key.name }
                .joinToString(";") { "${it.key.name},${it.value.value}" }
        }
    }

    private fun buildMarketLines(state: CareerState, lines: LineSink) {
        val market = state.market
        lines += "market.nextNegotiationId=${market.nextNegotiationId}"
        lines += "market.nextInstallmentId=${market.nextInstallmentId}"
        lines += "market.lastProcessedEpochDay=${market.lastProcessedEpochDay}"
        val negotiations = market.negotiations
        lines += "market.negotiation.count=${negotiations.size}"
        for ((index, negotiation) in negotiations.withIndex()) {
            val prefix = "market.negotiation.$index"
            lines += "$prefix.id=${negotiation.id}"
            lines += "$prefix.kind=${negotiation.kind.name}"
            lines += "$prefix.playerId=${negotiation.playerId.value}"
            lines += "$prefix.buyerClubId=${negotiation.buyerClubId.value}"
            lines += "$prefix.sellerClubId=${negotiation.sellerClubId?.value ?: -1L}"
            lines += "$prefix.status=${negotiation.status.name}"
            lines += "$prefix.terms=${termsCsv(negotiation.terms)}"
            lines += "$prefix.openedEpochDay=${negotiation.openedEpochDay}"
            lines += "$prefix.expiresEpochDay=${negotiation.expiresEpochDay}"
            lines += "$prefix.lastOfferFromClubId=${negotiation.lastOfferFromClubId.value}"
            lines += "$prefix.failureReason=" +
                (negotiation.failureReason.takeIf { it.isNotEmpty() }
                    ?.let { encodeText(it) } ?: "-")
            lines += "$prefix.history.count=${negotiation.history.size}"
            for ((historyIndex, offer) in negotiation.history.withIndex()) {
                lines += "$prefix.history.$historyIndex=" +
                    "${offer.epochDay},${offer.fromClubId.value}," +
                    "${termsCsv(offer.terms)},${encodeText(offer.response)}"
            }
        }
        val installments = market.installments
        lines += "market.installment.count=${installments.size}"
        for ((index, installment) in installments.withIndex()) {
            lines += "market.installment.$index=" + listOf(
                installment.id,
                installment.negotiationId,
                installment.playerId.value,
                installment.payerClubId.value,
                installment.receiverClubId.value,
                installment.amountEur,
                installment.dueEpochDay,
                installment.paidEpochDay ?: Long.MIN_VALUE,
            ).joinToString(",")
        }
        lines += "market.history.count=${market.history.size}"
        for ((index, record) in market.history.withIndex()) {
            lines += "market.history.$index=" + listOf(
                record.epochDay,
                record.kind.name,
                record.playerId.value,
                record.fromClubId?.value ?: -1L,
                record.toClubId.value,
                record.feeEur,
                record.weeklyWageEur,
            ).joinToString(",")
        }
    }

    private fun buildFinanceLedgerLines(state: CareerState, lines: LineSink) {
        lines += "finance.ledger.count=${state.financeLedger.size}"
        for ((index, entry) in state.financeLedger.withIndex()) {
            val prefix = "finance.ledger.$index"
            lines += "$prefix.key=${encodeText(entry.key)}"
            lines += "$prefix.epochDay=${entry.epochDay}"
            lines += "$prefix.clubId=${entry.clubId.value}"
            lines += "$prefix.type=${entry.type.name}"
            lines += "$prefix.amountEur=${entry.amountEur}"
            lines += "$prefix.balanceAfterEur=${entry.balanceAfterEur}"
            lines += "$prefix.reservedEur=${entry.reservedEur}"
            lines += "$prefix.counterpartyClubId=${entry.counterpartyClubId?.value ?: -1L}"
            lines += "$prefix.playerId=${entry.playerId?.value ?: -1L}"
            lines += "$prefix.detail=" +
                (entry.detail.takeIf { it.isNotEmpty() }
                    ?.let { encodeText(it) } ?: "-")
        }
    }

    private fun buildWorldLines(world: SeasonWorldState, lines: LineSink) {
        lines += "world.currentDate=${world.currentDate}"

        val competitions = world.competitions.values.sortedBy { it.competitionId.value }
        lines += "world.competition.count=${competitions.size}"
        for (competition in competitions) {
            buildCompetitionLines(competition, lines)
        }

        buildMembershipLines("world.leagueMembership", world.leagueMemberships, lines)
        buildMembershipLines("world.nextLeagueMembership", world.nextLeagueMemberships, lines)
        buildMembershipLines("world.estadualMembership", world.estadualMemberships, lines)

        lines += "world.mlsDivision.count=${world.mlsDivisionClubIds.size}"
        for ((index, division) in world.mlsDivisionClubIds.withIndex()) {
            lines += "world.mlsDivision.$index=${clubIdsCsv(division)}"
        }

        val ages = world.playerAges.entries.sortedBy { it.key.value }
        lines += "world.playerAge.count=${ages.size}"
        for ((playerId, age) in ages) {
            lines += "world.playerAge.${playerId.value}=$age"
        }

        val policies = world.prizePolicies.entries.sortedBy { it.key.value }
        lines += "world.prizePolicy.count=${policies.size}"
        for ((competitionId, policy) in policies) {
            requireKnownCompetition(competitionId, "prizePolicies")
            lines += "world.prizePolicy.${competitionId.value}=" +
                "${policy.basePrizeEur},${policy.positionStepEur},${policy.championBonusEur}"
        }

        lines += "world.completedSeason.count=${world.completedSeasons.size}"
        for ((index, summary) in world.completedSeasons.withIndex()) {
            requireKnownCompetition(summary.competitionId, "completedSeasons")
            val prefix = "world.completedSeason.$index"
            lines += "$prefix.competitionId=${summary.competitionId.value}"
            lines += "$prefix.seasonYear=${summary.seasonYear}"
            lines += "$prefix.championClubId=${nullableClubId(summary.championClubId)}"
            lines += "$prefix.regularSeasonChampionClubId=" +
                nullableClubId(summary.regularSeasonChampionClubId)
            lines += "$prefix.playoffWinnerClubId=${nullableClubId(summary.playoffWinnerClubId)}"
            lines += "$prefix.finalStandings=${clubIdsCsv(summary.finalStandings)}"
            lines += "$prefix.totalPrizePaidEur=${summary.totalPrizePaidEur}"
            lines += "$prefix.completedOn=${summary.completedOn}"
        }

        lines += "world.event.count=${world.eventLedger.size}"
        for ((index, event) in world.eventLedger.withIndex()) {
            event.competitionId?.let { requireKnownCompetition(it, "eventLedger") }
            val prefix = "world.event.$index"
            lines += "$prefix.key=${encodeText(event.key)}"
            lines += "$prefix.date=${event.date}"
            lines += "$prefix.type=${event.type.name}"
            lines += "$prefix.competitionId=${event.competitionId?.value ?: -1L}"
            lines += "$prefix.clubId=${nullableClubId(event.clubId)}"
            lines += "$prefix.amountEur=${event.amountEur}"
            lines += "$prefix.detail=${encodeText(event.detail)}"
        }

        // Inclui chaves processadas sem evento no ledger: são travas de
        // idempotência e precisam sobreviver ao save tanto quanto o ledger.
        val processedKeys = world.processedEventKeys.sorted()
        lines += "world.processedEventKey.count=${processedKeys.size}"
        for ((index, key) in processedKeys.withIndex()) {
            lines += "world.processedEventKey.$index=${encodeText(key)}"
        }

        lines += "world.annualRolloverYears=${world.annualRolloverYears.sorted().joinToString(",")}"
        lines += "world.movementSeasonYears=${world.movementSeasonYears.sorted().joinToString(",")}"
    }

    private fun buildCompetitionLines(competition: CompetitionSeasonState, lines: LineSink) {
        val prefix = "world.competition.${competition.competitionId.value}"
        lines += "$prefix.seasonYear=${competition.seasonYear}"
        lines += "$prefix.phase=${competition.phase.name}"
        lines += "$prefix.clubIds=${clubIdsCsv(competition.clubIds)}"
        lines += "$prefix.division.count=${competition.divisionClubIds.size}"
        for ((index, division) in competition.divisionClubIds.withIndex()) {
            lines += "$prefix.division.$index=${clubIdsCsv(division)}"
        }
        lines += "$prefix.playoffEntrants=${clubIdsCsv(competition.playoffEntrants)}"
        lines += "$prefix.regularSeasonChampionClubId=" +
            nullableClubId(competition.regularSeasonChampionClubId)
        lines += "$prefix.playoffWinnerClubId=${nullableClubId(competition.playoffWinnerClubId)}"
        lines += "$prefix.championClubId=${nullableClubId(competition.championClubId)}"
        lines += "$prefix.endProcessed=${if (competition.endProcessed) 1 else 0}"
        lines += "$prefix.totalPrizePaidEur=${competition.totalPrizePaidEur}"

        lines += "$prefix.match.count=${competition.matches.size}"
        for ((index, match) in competition.matches.withIndex()) {
            val matchPrefix = "$prefix.match.$index"
            lines += "$matchPrefix.id=${encodeText(match.id)}"
            lines += "$matchPrefix.competitionId=${match.competitionId.value}"
            lines += "$matchPrefix.seasonYear=${match.seasonYear}"
            lines += "$matchPrefix.stage=${match.stage.name}"
            lines += "$matchPrefix.round=${match.round}"
            lines += "$matchPrefix.date=${match.date}"
            lines += "$matchPrefix.homeClubId=${match.homeClubId.value}"
            lines += "$matchPrefix.awayClubId=${match.awayClubId.value}"
            lines += "$matchPrefix.leg=${match.leg}"
            lines += "$matchPrefix.tieId=${match.tieId?.let { encodeText(it) } ?: "-"}"
            lines += "$matchPrefix.homeSeed=${match.homeSeed ?: -1}"
            lines += "$matchPrefix.awaySeed=${match.awaySeed ?: -1}"
            lines += "$matchPrefix.outcome=${match.outcome?.let { outcomeCsv(it) } ?: "-"}"
        }

        // Tabela derivada gravada para validação no decode (ver doc da classe).
        val standings = derivedStandings(competition)
        lines += "$prefix.standings.count=${standings.size}"
        for ((index, row) in standings.withIndex()) {
            lines += "$prefix.standings.$index=" +
                "${row.position},${row.clubId.value},${row.played},${row.won}," +
                "${row.drawn},${row.lost},${row.goalsFor},${row.goalsAgainst}," +
                "${row.points},${row.fairPlayPoints}"
        }
    }

    private fun buildMembershipLines(
        prefix: String,
        memberships: Map<CompetitionId, List<ClubId>>,
        lines: LineSink,
    ) {
        val entries = memberships.entries.sortedBy { it.key.value }
        lines += "$prefix.count=${entries.size}"
        for ((competitionId, clubIds) in entries) {
            requireKnownCompetition(competitionId, prefix)
            lines += "$prefix.${competitionId.value}=${clubIdsCsv(clubIds)}"
        }
    }

    /**
     * Tabela da fase de pontos corridos recalculada dos resultados, no
     * formato de desempate da definição da competição. Competição sem
     * clubes (ainda não agendada) tem tabela vazia.
     */
    private fun derivedStandings(competition: CompetitionSeasonState): List<StandingRow> {
        val definition = requireNotNull(
            CompetitionDefinitions.byId(competition.competitionId),
        ) {
            "SaveCodec: competição desconhecida ${competition.competitionId.value} " +
                "(sem definição em CompetitionDefinitions)"
        }
        if (competition.clubIds.isEmpty()) return emptyList()
        val results = competition.leagueMatches.mapNotNull { match ->
            match.outcome?.let { outcome ->
                MatchResult(
                    homeClubId = match.homeClubId,
                    awayClubId = match.awayClubId,
                    homeGoals = outcome.homeGoals,
                    awayGoals = outcome.awayGoals,
                    homeYellowCards = outcome.homeYellowCards,
                    homeRedCards = outcome.homeRedCards,
                    awayYellowCards = outcome.awayYellowCards,
                    awayRedCards = outcome.awayRedCards,
                )
            }
        }
        return Standings.compute(competition.clubIds, results, definition.leagueFormat)
    }

    private fun requireKnownCompetition(competitionId: CompetitionId, where: String) {
        require(CompetitionDefinitions.byId(competitionId) != null) {
            "SaveCodec: competição desconhecida ${competitionId.value} em $where " +
                "(sem definição em CompetitionDefinitions)"
        }
    }

    private fun clubIdsCsv(clubIds: List<ClubId>): String =
        clubIds.joinToString(",") { it.value.toString() }

    private fun nullableClubId(clubId: ClubId?): String =
        (clubId?.value ?: -1L).toString()

    /**
     * Resultado completo em CSV, ordem fixa: gols casa/fora, amarelos
     * casa/fora, vermelhos casa/fora, vencedor nos pênaltis (-1 = nenhum),
     * xG em milésimos casa/fora, chutes casa/fora, chutes no alvo
     * casa/fora, posse do mandante em décimos de por cento.
     */
    private fun outcomeCsv(outcome: MatchOutcome): String = listOf(
        outcome.homeGoals,
        outcome.awayGoals,
        outcome.homeYellowCards,
        outcome.homeRedCards,
        outcome.awayYellowCards,
        outcome.awayRedCards,
        outcome.penaltyWinnerClubId?.value ?: -1L,
        outcome.homeXgMilli,
        outcome.awayXgMilli,
        outcome.homeShots,
        outcome.awayShots,
        outcome.homeShotsOnTarget,
        outcome.awayShotsOnTarget,
        outcome.homePossessionTenths,
    ).joinToString(",")

    // ---------------------------------------------------------------- decode

    /**
     * Lê um save (v0-v9 migrados, v10 carreira apenas ou v10 mundo completo).
     * Qualquer entrada ruim vira [SaveDecodeResult.Failure] tipado — esta
     * função não lança por dado.
     *
     * [maxSupportedContentVersion] é a versão do pacote de dados instalado:
     * save com `contentVersion` menor ou igual decodifica e mantém o
     * conteúdo gravado (a compatibilidade com o pacote é decisão de
     * [com.kaiser.promanager.core.data.SaveContentCompatibility], não deste
     * codec); save com conteúdo mais novo que o instalado é recusado.
     */
    fun decode(
        text: String,
        maxSupportedContentVersion: Int = CURRENT_CONTENT_VERSION,
    ): SaveDecodeResult {
        require(maxSupportedContentVersion >= 1) {
            "decode: maxSupportedContentVersion < 1"
        }
        return try {
            decodeInternal(text, maxSupportedContentVersion)
        } catch (e: DecodeFailure) {
            SaveDecodeResult.Failure(e.error)
        } catch (e: IllegalArgumentException) {
            // Invariante de domínio violada por valor fora da faixa.
            SaveDecodeResult.Failure(SaveError.OutOfBounds("save", e.message ?: "inválido"))
        }
    }

    private fun decodeInternal(
        text: String,
        maxSupportedContentVersion: Int,
    ): SaveDecodeResult {
        if (text.length > MAX_SAVE_CHARS) {
            fail(
                SaveError.Malformed(
                    "save maior que o limite de $MAX_SAVE_CHARS caracteres; nada foi importado",
                ),
            )
        }
        // Sem cópia quando o save já vem normalizado (caso do encode).
        val normalized = if ("\r\n" in text || text.endsWith('\n')) {
            text.replace("\r\n", "\n").trimEnd('\n')
        } else {
            text
        }
        if (normalized.isBlank()) fail(SaveError.NotASave)
        val allLines = splitLines(normalized)
        if (allLines.firstOrNull() != MAGIC) fail(SaveError.NotASave)

        // Cabeçalho: linhas chave=valor até a linha do checksum.
        val header = mutableMapOf<String, String>()
        var checksumIndex = -1
        for (i in 1 until allLines.size) {
            val line = allLines[i]
            val eq = line.indexOf('=')
            if (eq <= 0) fail(SaveError.Malformed("linha de cabeçalho sem '=': '$line'"))
            val key = line.substring(0, eq)
            val value = line.substring(eq + 1)
            if (key !in HEADER_KEYS) {
                // Cabeçalho com as 4 versões e sem checksum: a primeira
                // linha do payload não é chave de cabeçalho desconhecida,
                // é o checksum que falta — erro é o campo ausente.
                if (header.keys.containsAll(
                        listOf(
                            "schemaVersion", "contentVersion",
                            "engineVersion", "rngVersion",
                        ),
                    )
                ) {
                    fail(SaveError.MissingField("checksum"))
                }
                fail(SaveError.Malformed("chave de cabeçalho desconhecida: $key"))
            }
            if (header.put(key, value) != null) {
                fail(SaveError.Malformed("chave de cabeçalho duplicada: $key"))
            }
            if (key == "checksum") {
                checksumIndex = i
                break
            }
        }
        if (checksumIndex < 0) fail(SaveError.MissingField("checksum"))

        val schemaVersion = headerInt(header, "schemaVersion")
        val contentVersion = headerInt(header, "contentVersion")
        val engineVersion = headerInt(header, "engineVersion")
        val rngVersion = headerInt(header, "rngVersion")
        val declaredChecksum = header.getValue("checksum")

        if (schemaVersion < OLDEST_SUPPORTED_SCHEMA_VERSION ||
            schemaVersion > CURRENT_SCHEMA_VERSION
        ) {
            fail(
                SaveError.UnsupportedVersion(
                    field = "schemaVersion",
                    found = schemaVersion,
                    supported = CURRENT_SCHEMA_VERSION,
                ),
            )
        }
        if (contentVersion < 1 || contentVersion > maxSupportedContentVersion) {
            fail(
                SaveError.UnsupportedVersion(
                    field = "contentVersion",
                    found = contentVersion,
                    supported = maxSupportedContentVersion,
                ),
            )
        }
        if (engineVersion < 1 || engineVersion > CURRENT_ENGINE_VERSION) {
            fail(
                SaveError.UnsupportedVersion(
                    field = "engineVersion",
                    found = engineVersion,
                    supported = CURRENT_ENGINE_VERSION,
                ),
            )
        }
        // v0 gravava rngVersion=0 (só seed); a migração sobe para o atual.
        val expectedRngVersion = if (schemaVersion == 0) 0 else DeterministicRng.RNG_VERSION
        if (rngVersion != expectedRngVersion) {
            fail(
                SaveError.UnsupportedVersion(
                    field = "rngVersion",
                    found = rngVersion,
                    supported = DeterministicRng.RNG_VERSION,
                ),
            )
        }

        val payloadLines = allLines.subList(checksumIndex + 1, allLines.size)
        if (payloadLines.all { it.isBlank() }) {
            fail(SaveError.Malformed("payload vazio"))
        }
        val actualChecksum = checksumHexLines(payloadLines)
        if (actualChecksum != declaredChecksum) {
            fail(SaveError.CorruptedChecksum(expected = declaredChecksum, actual = actualChecksum))
        }

        // v10: expande a camada compacta direto para o mapa de campos
        // lógicos (sem materializar as linhas lógicas); v0..v9 já gravam
        // as linhas lógicas. Daqui em diante os leitores são os mesmos.
        val fields = if (schemaVersion >= 10) {
            parseCompactPayload(payloadLines)
        } else {
            parsePayload(payloadLines)
        }
        val consumed = HashSet<String>(fields.size + fields.size / 2)

        // v0/v1 não tinham save.kind: eram sempre carreira apenas. Do v2
        // em diante a chave é obrigatória e decide se há mundo para ler.
        val kind = if (schemaVersion >= 2) {
            requiredField(fields, consumed, "save.kind")
        } else {
            KIND_CAREER
        }
        if (kind != KIND_CAREER && kind != KIND_WORLD) {
            fail(SaveError.Malformed("save.kind desconhecido: '$kind'"))
        }

        val state = readCareer(fields, consumed, schemaVersion)
        val world = if (kind == KIND_WORLD) readWorld(fields, consumed, state) else null

        // Estrito: chave desconhecida é erro, não algo para ignorar em
        // silêncio (formato novo exige schemaVersion novo).
        val unknown = mutableListOf<String>()
        for (key in fields.keys) {
            if (key !in consumed) unknown += key
        }
        if (unknown.isNotEmpty()) {
            fail(SaveError.Malformed("chaves desconhecidas no payload: ${unknown.sorted()}"))
        }

        return SaveDecodeResult.Success(
            state = state,
            versions = SaveVersions(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                contentVersion = contentVersion,
                engineVersion = engineVersion,
                rngVersion = DeterministicRng.RNG_VERSION,
            ),
            migratedFromSchemaVersion = if (schemaVersion == CURRENT_SCHEMA_VERSION) {
                null
            } else {
                schemaVersion
            },
            world = world,
        )
    }

    /** split("\n") sem a lista que dobra de tamanho até 1M de linhas. */
    private fun splitLines(text: String): List<String> {
        val lines = ArrayList<String>(text.length / 16 + 16)
        var start = 0
        while (true) {
            val newline = text.indexOf('\n', start)
            if (newline < 0) {
                lines += text.substring(start)
                return lines
            }
            lines += text.substring(start, newline)
            start = newline + 1
        }
    }

    private fun parsePayload(payloadLines: List<String>): Map<String, String> {
        val fields = LinkedHashMap<String, String>(
            payloadLines.size + payloadLines.size / 2,
        )
        for (line in payloadLines) {
            val eq = line.indexOf('=')
            if (eq <= 0) fail(SaveError.Malformed("linha de payload sem '=': '$line'"))
            val key = line.substring(0, eq)
            val value = line.substring(eq + 1)
            if (fields.put(key, value) != null) {
                fail(SaveError.Malformed("chave duplicada no payload: $key"))
            }
        }
        return fields
    }

    /**
     * Payload v10: dicionário de IDs + linhas compactas expandidas para o
     * mesmo mapa de campos lógicos do [parsePayload], com a mesma
     * estriteza (duplicada é erro) e teto de expansão.
     */
    private fun parseCompactPayload(payloadLines: List<String>): Map<String, String> {
        val (ids, tokens, firstPayloadLine) = readDictionaries(payloadLines)
        if (firstPayloadLine >= payloadLines.size) {
            fail(SaveError.Malformed("payload v10 só com dicionário"))
        }
        val expander = PayloadExpander(ids, tokens)
        val fields = LinkedHashMap<String, String>(
            payloadLines.size + payloadLines.size / 2,
        )
        var expandedChars = 0L
        for (i in firstPayloadLine until payloadLines.size) {
            val (key, value) = expander.expandLine(payloadLines[i])
            expandedChars += key.length + value.length + 1L
            if (expandedChars > MAX_EXPANDED_CHARS) {
                fail(SaveError.Malformed("payload expandido acima do teto"))
            }
            if (fields.put(key, value) != null) {
                fail(SaveError.Malformed("chave duplicada no payload: $key"))
            }
        }
        return fields
    }

    private inline fun requiredField(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
        key: String,
    ): String {
        consumed += key
        return fields[key] ?: fail(SaveError.MissingField(key))
    }

    private fun readCareer(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
        schemaVersion: Int,
    ): CareerState {
        val isV0 = schemaVersion == 0
        val isV3 = schemaVersion >= 3
        val isV4 = schemaVersion >= 4
        val isV5 = schemaVersion >= 5
        val isV6 = schemaVersion >= 6
        val isV7 = schemaVersion >= 7
        val isV8 = schemaVersion >= 8
        val isV9 = schemaVersion >= 9

        fun field(key: String): String = requiredField(fields, consumed, key)

        val careerId = decodeText(field("career.id"), "career.id")
        val managerName = decodeText(field("career.managerName"), "career.managerName")
        // v6 grava avatar/tema do treinador; save anterior migra com
        // ausência declarada (null), nunca aparência/tema inventados.
        val managerAvatar = if (isV6) {
            field("career.managerAvatar").takeIf { it != "-" }
                ?.let { decodeText(it, "career.managerAvatar") }
        } else {
            null
        }
        val managerThemeId = if (isV6) {
            field("career.managerThemeId").takeIf { it != "-" }
                ?.let { decodeText(it, "career.managerThemeId") }
        } else {
            null
        }
        val currentClubRaw = parseLong(field("career.currentClubId"), "career.currentClubId")
        val seasonYear = parseInt(field("career.seasonYear"), "career.seasonYear")
        val currentDayIndex = parseInt(field("career.currentDayIndex"), "career.currentDayIndex")

        val rngSeed = parseLong(field("rng.seed"), "rng.seed")
        val streams = mutableMapOf<String, List<Long>>()
        if (!isV0) {
            for (key in fields.keys) {
                if (!key.startsWith("rng.stream.")) continue
                consumed += key
                val name = decodeText(key.removePrefix("rng.stream."), key)
                if (name in streams) {
                    fail(SaveError.Malformed("stream de RNG duplicado: '$name'"))
                }
                val parts = fields.getValue(key).split(",")
                if (parts.size != 4) {
                    fail(SaveError.Malformed("estado de stream com ${parts.size} longs: $key"))
                }
                streams[name] = parts.map { parseLong(it, key) }
            }
        }

        val playerCount = parseCount(field("player.count"), "player.count")
        val playerIds = collectIds(fields, "player")
        if (playerIds.size != playerCount) {
            fail(
                SaveError.Malformed(
                    "player.count=$playerCount mas há ${playerIds.size} jogadores no payload",
                ),
            )
        }
        val players = LinkedHashMap<PlayerId, PlayerCareerState>(playerCount * 2)
        for (id in playerIds) {
            val prefix = "player.$id"
            val clubRaw = parseLong(field("$prefix.clubId"), "$prefix.clubId")
            val injuryTypeRaw = field("$prefix.injuryType")
            val injuryWeeks = parseInt(field("$prefix.injuryWeeks"), "$prefix.injuryWeeks")
            val injuryDays = if (isV3) {
                parseInt(field("$prefix.injuryDays"), "$prefix.injuryDays")
            } else {
                injuryWeeks * 7
            }
            val injuryCauseRaw = if (isV3) field("$prefix.injuryCause") else "-"
            val injuryOccurred = if (isV3) {
                parseLong(
                    field("$prefix.injuryOccurredEpochDay"),
                    "$prefix.injuryOccurredEpochDay",
                )
            } else {
                -1L
            }
            val contractUntil = parseInt(field("$prefix.contractUntil"), "$prefix.contractUntil")
            val contractWage = parseLong(field("$prefix.contractWage"), "$prefix.contractWage")
            val releaseClause = parseLong(field("$prefix.releaseClause"), "$prefix.releaseClause")
            val sellOnPercent = if (isV3) {
                parseInt(field("$prefix.sellOnPercent"), "$prefix.sellOnPercent")
            } else {
                0
            }
            val sellOnClubRaw = if (isV3) {
                parseLong(field("$prefix.sellOnClubId"), "$prefix.sellOnClubId")
            } else {
                -1L
            }
            val stats = parseStats(field("$prefix.stats"), "$prefix.stats", isV3)
            val suspensions = if (isV3) {
                val count = parseCount(
                    field("$prefix.suspension.count"), "$prefix.suspension.count",
                )
                (0 until count).map { index ->
                    val key = "$prefix.suspension.$index"
                    val parts = field(key).split(",")
                    if (parts.size != 4) {
                        fail(SaveError.Malformed("$key deve ter 4 campos"))
                    }
                    SuspensionState(
                        competitionId = CompetitionId(parsePositiveLong(parts[0], key)),
                        matchesRemaining = parseInt(parts[1], key),
                        accumulatedYellowCards = parseInt(parts[2], key),
                        reason = if (parts[3].isEmpty()) "" else decodeText(parts[3], key),
                    )
                }
            } else {
                emptyList()
            }
            val loanRaw = if (isV3) field("$prefix.loan") else "-"
            val loan = if (loanRaw == "-") {
                null
            } else {
                val parts = loanRaw.split(",")
                if (parts.size != 7) {
                    fail(SaveError.Malformed("$prefix.loan deve ter 7 campos"))
                }
                val buyOption = parseLong(parts[4], "$prefix.loan")
                val obligation = parseInt(parts[5], "$prefix.loan")
                LoanState(
                    parentClubId = ClubId(parsePositiveLong(parts[0], "$prefix.loan")),
                    untilSeasonYear = parseInt(parts[1], "$prefix.loan"),
                    wageSharePercent = parseInt(parts[2], "$prefix.loan"),
                    loanFeeEur = parseLong(parts[3], "$prefix.loan"),
                    buyOptionEur = if (buyOption == -1L) null else buyOption,
                    buyObligationMinutes = if (obligation == -1) null else obligation,
                    recallAllowed = parseBool(parts[6], "$prefix.loan"),
                )
            }
            val promisedRaw = if (isV3) {
                parseInt(field("$prefix.promisedMinutes"), "$prefix.promisedMinutes")
            } else {
                -1
            }
            val currentAttributes = if (isV4) {
                val raw = field("$prefix.currentAttributes")
                if (raw == "-") null else parseAttributes(raw, "$prefix.currentAttributes")
            } else {
                null
            }
            val acuteLoadMilli = if (isV4) {
                parseInt(field("$prefix.acuteLoadMilli"), "$prefix.acuteLoadMilli")
            } else {
                0
            }
            val chronicLoadMilli = if (isV4) {
                parseInt(field("$prefix.chronicLoadMilli"), "$prefix.chronicLoadMilli")
            } else {
                0
            }
            val developmentProgressMilli = if (isV4) {
                parseInt(
                    field("$prefix.developmentProgressMilli"),
                    "$prefix.developmentProgressMilli",
                )
            } else {
                0
            }
            // v9 grava o resíduo fracionário da moral; save anterior
            // migra com resíduo zero, sem inventar fração.
            val moraleProgressMilli = if (isV9) {
                parseInt(
                    field("$prefix.moraleProgressMilli"),
                    "$prefix.moraleProgressMilli",
                )
            } else {
                0
            }
            val lastTrainingEpochDay = if (isV4) {
                parseLong(field("$prefix.lastTrainingEpochDay"), "$prefix.lastTrainingEpochDay")
            } else {
                -1L
            }
            val player = PlayerCareerState(
                playerId = PlayerId(id),
                clubId = if (clubRaw == -1L) null else ClubId(clubRaw),
                currentOverall = parseInt(field("$prefix.currentOverall"), "$prefix.currentOverall"),
                currentPotential = parseInt(
                    field("$prefix.currentPotential"), "$prefix.currentPotential",
                ),
                fitness = parseInt(field("$prefix.fitness"), "$prefix.fitness"),
                // v0 não tinha moral/forma: migração usa o neutro.
                morale = if (isV0) 50 else parseInt(field("$prefix.morale"), "$prefix.morale"),
                moraleProgressMilli = moraleProgressMilli,
                form = if (isV0) 50 else parseInt(field("$prefix.form"), "$prefix.form"),
                injury = if (injuryTypeRaw == "-") {
                    null
                } else {
                    InjuryState(
                        type = decodeText(injuryTypeRaw, "$prefix.injuryType"),
                        daysRemaining = injuryDays,
                        cause = if (injuryCauseRaw == "-") {
                            ""
                        } else {
                            decodeText(injuryCauseRaw, "$prefix.injuryCause")
                        },
                        occurredEpochDay = injuryOccurred,
                    )
                },
                contract = if (contractUntil == -1) {
                    null
                } else {
                    ContractState(
                        untilSeasonYear = contractUntil,
                        weeklyWageEur = contractWage,
                        releaseClauseEur = if (releaseClause == -1L) null else releaseClause,
                        sellOnPercent = sellOnPercent,
                        sellOnClubId = if (sellOnClubRaw == -1L) {
                            null
                        } else {
                            ClubId(sellOnClubRaw)
                        },
                    )
                },
                stats = stats,
                accumulatedFatigue = if (isV3) {
                    parseInt(field("$prefix.accumulatedFatigue"), "$prefix.accumulatedFatigue")
                } else {
                    0
                },
                suspensions = suspensions,
                squadRole = if (isV3) {
                    parseEnum<SquadRole>(field("$prefix.squadRole"), "$prefix.squadRole")
                } else {
                    SquadRole.ROTATION
                },
                promisedMinutesPerMatch = if (promisedRaw == -1) null else promisedRaw,
                promiseDebtMinutes = if (isV3) {
                    parseInt(field("$prefix.promiseDebtMinutes"), "$prefix.promiseDebtMinutes")
                } else {
                    0
                },
                tacticalFamiliarity = if (isV3) {
                    parseInt(field("$prefix.tacticalFamiliarity"), "$prefix.tacticalFamiliarity")
                } else {
                    50
                },
                loan = loan,
                transferListed = isV3 &&
                    parseBool(field("$prefix.transferListed"), "$prefix.transferListed"),
                loanListed = isV3 &&
                    parseBool(field("$prefix.loanListed"), "$prefix.loanListed"),
                currentAttributes = currentAttributes,
                acuteLoadMilli = acuteLoadMilli,
                chronicLoadMilli = chronicLoadMilli,
                developmentProgressMilli = developmentProgressMilli,
                lastTrainingEpochDay = lastTrainingEpochDay,
            )
            players[player.playerId] = player
        }

        val clubCount = parseCount(field("club.count"), "club.count")
        val clubIds = collectIds(fields, "club")
        if (clubIds.size != clubCount) {
            fail(
                SaveError.Malformed(
                    "club.count=$clubCount mas há ${clubIds.size} clubes no payload",
                ),
            )
        }
        val clubs = LinkedHashMap<ClubId, ClubCareerState>(clubCount * 2)
        for (id in clubIds) {
            val prefix = "club.$id"
            val familiarity = if (isV3) {
                val count = parseCount(
                    field("$prefix.presetFamiliarity.count"),
                    "$prefix.presetFamiliarity.count",
                )
                (0 until count).associate { index ->
                    val key = "$prefix.presetFamiliarity.$index"
                    val parts = field(key).split(",")
                    if (parts.size != 2) {
                        fail(SaveError.Malformed("$key deve ter 2 campos"))
                    }
                    decodeText(parts[0], key) to parseInt(parts[1], key)
                }
            } else {
                emptyMap()
            }
            val finance = if (isV3) {
                val financeKey = "$prefix.finance"
                val parts = field(financeKey).split(",")
                if (parts.size != 8) {
                    fail(SaveError.Malformed("$financeKey deve ter 8 números"))
                }
                val values = parts.map { parseLong(it, financeKey) }
                ClubFinanceState(
                    transferBudgetEur = values[0],
                    wageBudgetWeeklyEur = values[1],
                    sponsorWeeklyIncomeEur = values[2],
                    ticketPriceEur = values[3],
                    operatingCostWeeklyEur = values[4],
                    seasonTransferSpendEur = values[5],
                    seasonTransferIncomeEur = values[6],
                    lastBoardInjectionSeasonYear = values[7].toInt(),
                    health = parseEnum<FinancialHealth>(
                        field("$prefix.financialHealth"), "$prefix.financialHealth",
                    ),
                )
            } else {
                ClubFinanceState()
            }
            val club = ClubCareerState(
                clubId = ClubId(id),
                balanceEur = parseLong(field("$prefix.balanceEur"), "$prefix.balanceEur"),
                morale = parseInt(field("$prefix.morale"), "$prefix.morale"),
                // v0 não tinha confiança da diretoria: migração usa o neutro.
                boardConfidence = if (isV0) {
                    50
                } else {
                    parseInt(field("$prefix.boardConfidence"), "$prefix.boardConfidence")
                },
                tacticalPresetId = decodeText(
                    field("$prefix.tacticalPresetId"), "$prefix.tacticalPresetId",
                ),
                cohesion = if (isV3) {
                    parseInt(field("$prefix.cohesion"), "$prefix.cohesion")
                } else {
                    50
                },
                presetFamiliarity = familiarity,
                lastStartingXi = if (isV3) {
                    val raw = field("$prefix.lastStartingXi")
                    if (raw.isEmpty()) {
                        emptyList()
                    } else {
                        raw.split(",").map {
                            PlayerId(parsePositiveLong(it, "$prefix.lastStartingXi"))
                        }
                    }
                } else {
                    emptyList()
                },
                finance = finance,
            )
            clubs[club.clubId] = club
        }

        return CareerState(
            careerId = careerId,
            managerName = managerName,
            managerAvatar = managerAvatar,
            managerThemeId = managerThemeId,
            currentClubId = if (currentClubRaw == -1L) null else ClubId(currentClubRaw),
            seasonYear = seasonYear,
            currentDayIndex = currentDayIndex,
            players = players,
            clubs = clubs,
            rng = RngStateSnapshot(seed = rngSeed, streams = streams),
            market = if (isV3) readMarket(fields, consumed) else MarketState(),
            financeLedger = if (isV3) readFinanceLedger(fields, consumed) else emptyList(),
            development = if (isV4) {
                readDevelopment(fields, consumed)
            } else {
                DevelopmentState()
            },
            generatedPlayers = if (isV4) {
                readGeneratedPlayers(fields, consumed)
            } else {
                emptyMap()
            },
            // v0..v4 não tinham gestão: migra vazia, sem fabricar
            // objetivo, funcionário, mensagem ou histórico. Em v5 a
            // seção é obrigatória e ausência/truncamento é erro tipado.
            management = if (isV5) {
                readManagement(fields, consumed)
            } else {
                ManagementState()
            },
            // v0..v6 não gravavam escalação: migra sem táticas e o
            // auxiliar monta na primeira necessidade.
            tactics = if (isV7) {
                readTactics(fields, consumed)
            } else {
                emptyMap()
            },
            // v0..v7 não tinham aposentadoria: migra vazio, sem
            // aposentar ninguém retroativamente. Em v8 a seção é
            // obrigatória e ausência/truncamento é erro tipado.
            retirement = if (isV8) {
                readRetirement(fields, consumed)
            } else {
                RetirementState()
            },
        )
    }

    private fun readRetirement(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): RetirementState {
        fun field(key: String): String = requiredField(fields, consumed, key)

        val announcementCount = parseCount(
            field("retirement.announcement.count"),
            "retirement.announcement.count",
        )
        val announcements = mutableMapOf<PlayerId, RetirementAnnouncement>()
        for (index in 0 until announcementCount) {
            val prefix = "retirement.announcement.$index"
            val playerId = PlayerId(
                parsePositiveLong(field("$prefix.playerId"), "$prefix.playerId"),
            )
            val clubRaw = parseLong(field("$prefix.clubId"), "$prefix.clubId")
            val announcement = RetirementAnnouncement(
                playerId = playerId,
                clubId = if (clubRaw == -1L) null else ClubId(clubRaw),
                announcedEpochDay = parseLong(
                    field("$prefix.announcedEpochDay"),
                    "$prefix.announcedEpochDay",
                ),
                effectiveSeasonYear = parseInt(
                    field("$prefix.effectiveSeasonYear"),
                    "$prefix.effectiveSeasonYear",
                ),
                probabilityMilli = parseInt(
                    field("$prefix.probabilityMilli"), "$prefix.probabilityMilli",
                ),
                reason = decodeText(field("$prefix.reason"), "$prefix.reason"),
            )
            if (announcements.put(playerId, announcement) != null) {
                fail(
                    SaveError.Malformed(
                        "retirement.announcement duplicado: ${playerId.value}",
                    ),
                )
            }
        }

        val exitCount = parseCount(
            field("retirement.exit.count"), "retirement.exit.count",
        )
        val exits = (0 until exitCount).map { index ->
            val prefix = "retirement.exit.$index"
            val lastClubRaw = parseLong(
                field("$prefix.lastClubId"), "$prefix.lastClubId",
            )
            PlayerExitRecord(
                playerId = PlayerId(
                    parsePositiveLong(field("$prefix.playerId"), "$prefix.playerId"),
                ),
                playerName = decodeText(
                    field("$prefix.playerName"), "$prefix.playerName",
                ),
                lastClubId = if (lastClubRaw == -1L) {
                    null
                } else {
                    ClubId(lastClubRaw)
                },
                age = parseInt(field("$prefix.age"), "$prefix.age"),
                overall = parseInt(field("$prefix.overall"), "$prefix.overall"),
                reason = parseEnum<PlayerExitReason>(
                    field("$prefix.reason"), "$prefix.reason",
                ),
                exitEpochDay = parseLong(
                    field("$prefix.exitEpochDay"), "$prefix.exitEpochDay",
                ),
                seasonYear = parseInt(
                    field("$prefix.seasonYear"), "$prefix.seasonYear",
                ),
                finalSeasonStats = parseStats(
                    field("$prefix.finalSeasonStats"),
                    "$prefix.finalSeasonStats",
                    isV3 = true,
                ),
                professionalMinutes = parseInt(
                    field("$prefix.professionalMinutes"),
                    "$prefix.professionalMinutes",
                ),
            )
        }
        if (exits.map { it.playerId }.distinct().size != exits.size) {
            fail(SaveError.Malformed("retirement.exit com jogador duplicado"))
        }

        val freeAgentCount = parseCount(
            field("retirement.freeAgentSince.count"),
            "retirement.freeAgentSince.count",
        )
        val freeAgentSince = mutableMapOf<PlayerId, Long>()
        for (index in 0 until freeAgentCount) {
            val key = "retirement.freeAgentSince.$index"
            val parts = field(key).split(",")
            if (parts.size != 2) {
                fail(SaveError.Malformed("$key deve ter 2 campos"))
            }
            val playerId = PlayerId(parsePositiveLong(parts[0], key))
            if (freeAgentSince.put(playerId, parseLong(parts[1], key)) != null) {
                fail(SaveError.Malformed("$key duplicado: ${playerId.value}"))
            }
        }

        fun readKeys(prefix: String): Set<String> {
            val count = parseCount(field("$prefix.count"), "$prefix.count")
            val keys = (0 until count).map { index ->
                decodeText(field("$prefix.$index"), "$prefix.$index")
            }
            if (keys.distinct().size != keys.size) {
                fail(SaveError.Malformed("$prefix com chave duplicada"))
            }
            return keys.toSet()
        }

        return RetirementState(
            announcements = announcements,
            exits = exits,
            freeAgentSinceEpochDay = freeAgentSince,
            processedAnnouncementKeys =
                readKeys("retirement.processedAnnouncementKey"),
            processedExitKeys = readKeys("retirement.processedExitKey"),
        )
    }


    private fun readTactics(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): Map<ClubId, ClubTacticsState> {
        fun field(key: String): String = requiredField(fields, consumed, key)
        val count = parseCount(field("tactics.count"), "tactics.count")
        val clubIds = collectIds(fields, "tactics")
        if (clubIds.size != count) {
            fail(
                SaveError.Malformed(
                    "tactics.count=$count mas há ${clubIds.size} clubes no payload",
                ),
            )
        }
        val result = mutableMapOf<ClubId, ClubTacticsState>()
        for (id in clubIds) {
            val prefix = "tactics.$id"
            val startersRaw = field("$prefix.starters")
            val starters = if (startersRaw.isEmpty()) {
                emptyList()
            } else {
                startersRaw.split(";").map { entry ->
                    val parts = entry.split(",")
                    if (parts.size != 3) {
                        fail(SaveError.Malformed("$prefix.starters deve ter 3 campos por vaga"))
                    }
                    LineupSlot(
                        position = parseEnum<Position>(parts[0], "$prefix.starters"),
                        playerId = PlayerId(
                            parsePositiveLong(parts[1], "$prefix.starters"),
                        ),
                        instruction = parseEnum<RoleInstruction>(
                            parts[2], "$prefix.starters",
                        ),
                    )
                }
            }
            val benchRaw = field("$prefix.bench")
            val bench = if (benchRaw.isEmpty()) {
                emptyList()
            } else {
                benchRaw.split(",").map {
                    PlayerId(parsePositiveLong(it, "$prefix.bench"))
                }
            }
            val takersRaw = field("$prefix.takers")
            val takers = if (takersRaw.isEmpty()) {
                emptyMap()
            } else {
                takersRaw.split(";").associate { entry ->
                    val parts = entry.split(",")
                    if (parts.size != 2) {
                        fail(SaveError.Malformed("$prefix.takers deve ter 2 campos por cobrança"))
                    }
                    parseEnum<SetPieceDuty>(parts[0], "$prefix.takers") to
                        PlayerId(parsePositiveLong(parts[1], "$prefix.takers"))
                }
            }
            val captainRaw = parseLong(field("$prefix.captainId"), "$prefix.captainId")
            result[ClubId(id)] = ClubTacticsState(
                formation = parseEnum<Formation>(
                    field("$prefix.formation"), "$prefix.formation",
                ),
                starters = starters,
                bench = bench,
                captainId = if (captainRaw == -1L) {
                    null
                } else {
                    PlayerId(parsePositiveLong(captainRaw.toString(), "$prefix.captainId"))
                },
                setPieceTakers = takers,
                assistantManaged = parseBool(
                    field("$prefix.assistantManaged"), "$prefix.assistantManaged",
                ),
            )
        }
        return result
    }

    private fun parseTerms(raw: String, field: String): NegotiationTerms {
        val parts = raw.split(",")
        if (parts.size != 14) {
            fail(SaveError.Malformed("$field deve ter 14 números, veio ${parts.size}"))
        }
        fun longAt(index: Int): Long = parseLong(parts[index], field)
        fun intAt(index: Int): Int = parseInt(parts[index], field)
        val releaseClause = longAt(8)
        val buyOption = longAt(11)
        val obligation = intAt(12)
        return NegotiationTerms(
            feeEur = longAt(0),
            upfrontEur = longAt(1),
            installmentCount = intAt(2),
            installmentEur = longAt(3),
            installmentIntervalMonths = intAt(4),
            weeklyWageEur = longAt(5),
            contractYears = intAt(6),
            signingBonusEur = longAt(7),
            releaseClauseEur = if (releaseClause == -1L) null else releaseClause,
            sellOnPercent = intAt(9),
            loanWageSharePercent = intAt(10),
            loanBuyOptionEur = if (buyOption == -1L) null else buyOption,
            loanBuyObligationMinutes = if (obligation == -1) null else obligation,
            loanRecallAllowed = parseBool(parts[13], field),
        )
    }

    private fun readMarket(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): MarketState {
        fun field(key: String): String = requiredField(fields, consumed, key)
        val negotiationCount = parseCount(
            field("market.negotiation.count"), "market.negotiation.count",
        )
        val negotiations = (0 until negotiationCount).map { index ->
            val prefix = "market.negotiation.$index"
            val historyCount = parseCount(
                field("$prefix.history.count"), "$prefix.history.count",
            )
            val history = (0 until historyCount).map { historyIndex ->
                val key = "$prefix.history.$historyIndex"
                val parts = field(key).split(",")
                // epochDay, fromClubId, 14 campos de termos, resposta em hex.
                if (parts.size != 17) {
                    fail(SaveError.Malformed("$key deve ter 17 campos"))
                }
                OfferRecord(
                    epochDay = parseLong(parts[0], key),
                    fromClubId = ClubId(parsePositiveLong(parts[1], key)),
                    terms = parseTerms(parts.subList(2, 16).joinToString(","), key),
                    response = decodeText(parts[16], key),
                )
            }
            val failureRaw = field("$prefix.failureReason")
            NegotiationState(
                id = parsePositiveLong(field("$prefix.id"), "$prefix.id"),
                kind = parseEnum<NegotiationKind>(field("$prefix.kind"), "$prefix.kind"),
                playerId = PlayerId(parsePositiveLong(field("$prefix.playerId"), "$prefix.playerId")),
                buyerClubId = ClubId(
                    parsePositiveLong(field("$prefix.buyerClubId"), "$prefix.buyerClubId"),
                ),
                sellerClubId = parseNullableClubId(
                    field("$prefix.sellerClubId"), "$prefix.sellerClubId",
                ),
                status = parseEnum<NegotiationStatus>(
                    field("$prefix.status"), "$prefix.status",
                ),
                terms = parseTerms(field("$prefix.terms"), "$prefix.terms"),
                openedEpochDay = parseLong(field("$prefix.openedEpochDay"), "$prefix.openedEpochDay"),
                expiresEpochDay = parseLong(
                    field("$prefix.expiresEpochDay"), "$prefix.expiresEpochDay",
                ),
                lastOfferFromClubId = ClubId(
                    parsePositiveLong(
                        field("$prefix.lastOfferFromClubId"), "$prefix.lastOfferFromClubId",
                    ),
                ),
                history = history,
                failureReason = if (failureRaw == "-") {
                    ""
                } else {
                    decodeText(failureRaw, "$prefix.failureReason")
                },
            )
        }
        val installmentCount = parseCount(
            field("market.installment.count"), "market.installment.count",
        )
        val installments = (0 until installmentCount).map { index ->
            val key = "market.installment.$index"
            val parts = field(key).split(",")
            if (parts.size != 8) fail(SaveError.Malformed("$key deve ter 8 campos"))
            val paidRaw = parseLong(parts[7], key)
            InstallmentState(
                id = parsePositiveLong(parts[0], key),
                negotiationId = parsePositiveLong(parts[1], key),
                playerId = PlayerId(parsePositiveLong(parts[2], key)),
                payerClubId = ClubId(parsePositiveLong(parts[3], key)),
                receiverClubId = ClubId(parsePositiveLong(parts[4], key)),
                amountEur = parseLong(parts[5], key),
                dueEpochDay = parseLong(parts[6], key),
                paidEpochDay = if (paidRaw == Long.MIN_VALUE) null else paidRaw,
            )
        }
        val historyCount = parseCount(field("market.history.count"), "market.history.count")
        val history = (0 until historyCount).map { index ->
            val key = "market.history.$index"
            val parts = field(key).split(",")
            if (parts.size != 7) fail(SaveError.Malformed("$key deve ter 7 campos"))
            TransferRecord(
                epochDay = parseLong(parts[0], key),
                kind = parseEnum<NegotiationKind>(parts[1], key),
                playerId = PlayerId(parsePositiveLong(parts[2], key)),
                fromClubId = parseNullableClubId(parts[3], key),
                toClubId = ClubId(parsePositiveLong(parts[4], key)),
                feeEur = parseLong(parts[5], key),
                weeklyWageEur = parseLong(parts[6], key),
            )
        }
        return MarketState(
            negotiations = negotiations,
            installments = installments,
            history = history,
            nextNegotiationId = parsePositiveLong(
                field("market.nextNegotiationId"), "market.nextNegotiationId",
            ),
            nextInstallmentId = parsePositiveLong(
                field("market.nextInstallmentId"), "market.nextInstallmentId",
            ),
            lastProcessedEpochDay = parseLong(
                field("market.lastProcessedEpochDay"), "market.lastProcessedEpochDay",
            ),
        )
    }

    private fun readFinanceLedger(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): List<FinanceLedgerEntry> {
        fun field(key: String): String = requiredField(fields, consumed, key)
        val count = parseCount(field("finance.ledger.count"), "finance.ledger.count")
        return (0 until count).map { index ->
            val prefix = "finance.ledger.$index"
            val detailRaw = field("$prefix.detail")
            val playerRaw = parseLong(field("$prefix.playerId"), "$prefix.playerId")
            FinanceLedgerEntry(
                key = decodeText(field("$prefix.key"), "$prefix.key"),
                epochDay = parseLong(field("$prefix.epochDay"), "$prefix.epochDay"),
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                type = parseEnum<FinanceEntryType>(field("$prefix.type"), "$prefix.type"),
                amountEur = parseLong(field("$prefix.amountEur"), "$prefix.amountEur"),
                balanceAfterEur = parseLong(
                    field("$prefix.balanceAfterEur"), "$prefix.balanceAfterEur",
                ),
                reservedEur = parseLong(field("$prefix.reservedEur"), "$prefix.reservedEur"),
                counterpartyClubId = parseNullableClubId(
                    field("$prefix.counterpartyClubId"), "$prefix.counterpartyClubId",
                ),
                playerId = when {
                    playerRaw == -1L -> null
                    playerRaw > 0L -> PlayerId(playerRaw)
                    else -> fail(SaveError.OutOfBounds("$prefix.playerId", playerRaw.toString()))
                },
                detail = if (detailRaw == "-") "" else decodeText(detailRaw, "$prefix.detail"),
            )
        }
    }

    private fun readWorld(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
        career: CareerState,
    ): SeasonWorldState {
        fun field(key: String): String = requiredField(fields, consumed, key)

        val currentDate = parseDate(field("world.currentDate"), "world.currentDate")

        val competitionCount = parseCount(
            field("world.competition.count"), "world.competition.count",
        )
        val competitionIds = collectIds(fields, "world.competition")
        if (competitionIds.size != competitionCount) {
            fail(
                SaveError.Malformed(
                    "world.competition.count=$competitionCount mas há " +
                        "${competitionIds.size} competições no payload",
                ),
            )
        }
        val competitions = mutableMapOf<CompetitionId, CompetitionSeasonState>()
        for (id in competitionIds) {
            val competition = readCompetition(fields, consumed, CompetitionId(id))
            competitions[competition.competitionId] = competition
        }

        val leagueMemberships = readMemberships(fields, consumed, "world.leagueMembership")
        val nextLeagueMemberships = readMemberships(fields, consumed, "world.nextLeagueMembership")
        val estadualMemberships = readMemberships(fields, consumed, "world.estadualMembership")

        val mlsDivisionCount = parseCount(
            field("world.mlsDivision.count"), "world.mlsDivision.count",
        )
        val mlsDivisionClubIds = (0 until mlsDivisionCount).map { index ->
            val key = "world.mlsDivision.$index"
            parseClubIdList(field(key), key)
        }

        val playerAgeCount = parseCount(field("world.playerAge.count"), "world.playerAge.count")
        val playerAgeIds = collectIds(fields, "world.playerAge")
        if (playerAgeIds.size != playerAgeCount) {
            fail(
                SaveError.Malformed(
                    "world.playerAge.count=$playerAgeCount mas há " +
                        "${playerAgeIds.size} idades no payload",
                ),
            )
        }
        val playerAges = mutableMapOf<PlayerId, Int>()
        for (id in playerAgeIds) {
            val key = "world.playerAge.$id"
            playerAges[PlayerId(id)] = parseInt(field(key), key)
        }

        val prizePolicyCount = parseCount(
            field("world.prizePolicy.count"), "world.prizePolicy.count",
        )
        val prizePolicyIds = collectIds(fields, "world.prizePolicy")
        if (prizePolicyIds.size != prizePolicyCount) {
            fail(
                SaveError.Malformed(
                    "world.prizePolicy.count=$prizePolicyCount mas há " +
                        "${prizePolicyIds.size} políticas no payload",
                ),
            )
        }
        val prizePolicies = mutableMapOf<CompetitionId, CompetitionPrizePolicy>()
        for (id in prizePolicyIds) {
            val competitionId = CompetitionId(id)
            checkKnownCompetition(competitionId, "world.prizePolicy.$id")
            val key = "world.prizePolicy.$id"
            val parts = field(key).split(",")
            if (parts.size != 3) {
                fail(SaveError.Malformed("$key deve ter 3 números, veio ${parts.size}"))
            }
            val values = parts.map { parseLong(it, key) }
            prizePolicies[competitionId] = CompetitionPrizePolicy(
                basePrizeEur = values[0],
                positionStepEur = values[1],
                championBonusEur = values[2],
            )
        }

        val completedSeasonCount = parseCount(
            field("world.completedSeason.count"), "world.completedSeason.count",
        )
        val completedSeasons = (0 until completedSeasonCount).map { index ->
            val prefix = "world.completedSeason.$index"
            val competitionId = CompetitionId(
                parsePositiveLong(
                    field("$prefix.competitionId"), "$prefix.competitionId",
                ),
            )
            checkKnownCompetition(competitionId, "$prefix.competitionId")
            CompetitionSeasonSummary(
                competitionId = competitionId,
                seasonYear = parseInt(field("$prefix.seasonYear"), "$prefix.seasonYear"),
                championClubId = parseNullableClubId(
                    field("$prefix.championClubId"), "$prefix.championClubId",
                ),
                regularSeasonChampionClubId = parseNullableClubId(
                    field("$prefix.regularSeasonChampionClubId"),
                    "$prefix.regularSeasonChampionClubId",
                ),
                playoffWinnerClubId = parseNullableClubId(
                    field("$prefix.playoffWinnerClubId"), "$prefix.playoffWinnerClubId",
                ),
                finalStandings = parseClubIdList(
                    field("$prefix.finalStandings"), "$prefix.finalStandings",
                ),
                totalPrizePaidEur = parseLong(
                    field("$prefix.totalPrizePaidEur"), "$prefix.totalPrizePaidEur",
                ),
                completedOn = parseDate(field("$prefix.completedOn"), "$prefix.completedOn"),
            )
        }

        val eventCount = parseCount(field("world.event.count"), "world.event.count")
        val eventLedger = (0 until eventCount).map { index ->
            val prefix = "world.event.$index"
            val competitionRaw = parseLong(
                field("$prefix.competitionId"), "$prefix.competitionId",
            )
            val competitionId = when {
                competitionRaw == -1L -> null
                competitionRaw > 0L -> CompetitionId(competitionRaw)
                else -> fail(SaveError.OutOfBounds("$prefix.competitionId", competitionRaw.toString()))
            }
            if (competitionId != null) {
                checkKnownCompetition(competitionId, "$prefix.competitionId")
            }
            SeasonEvent(
                key = decodeText(field("$prefix.key"), "$prefix.key"),
                date = parseDate(field("$prefix.date"), "$prefix.date"),
                type = parseEnum<SeasonEventType>(field("$prefix.type"), "$prefix.type"),
                competitionId = competitionId,
                clubId = parseNullableClubId(field("$prefix.clubId"), "$prefix.clubId"),
                amountEur = parseLong(field("$prefix.amountEur"), "$prefix.amountEur"),
                detail = decodeText(field("$prefix.detail"), "$prefix.detail"),
            )
        }

        val processedKeyCount = parseCount(
            field("world.processedEventKey.count"), "world.processedEventKey.count",
        )
        val processedKeys = (0 until processedKeyCount).map { index ->
            val key = "world.processedEventKey.$index"
            decodeText(field(key), key)
        }
        if (processedKeys.distinct().size != processedKeys.size) {
            fail(SaveError.Malformed("world.processedEventKey com chaves duplicadas"))
        }

        val annualRolloverYears = parseYearSet(
            field("world.annualRolloverYears"), "world.annualRolloverYears",
        )
        val movementSeasonYears = parseYearSet(
            field("world.movementSeasonYears"), "world.movementSeasonYears",
        )

        return SeasonWorldState(
            career = career,
            currentDate = currentDate,
            competitions = competitions,
            leagueMemberships = leagueMemberships,
            nextLeagueMemberships = nextLeagueMemberships,
            estadualMemberships = estadualMemberships,
            mlsDivisionClubIds = mlsDivisionClubIds,
            playerAges = playerAges,
            prizePolicies = prizePolicies,
            completedSeasons = completedSeasons,
            eventLedger = eventLedger,
            processedEventKeys = processedKeys.toSet(),
            annualRolloverYears = annualRolloverYears,
            movementSeasonYears = movementSeasonYears,
        )
    }

    private fun readCompetition(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
        competitionId: CompetitionId,
    ): CompetitionSeasonState {
        fun field(key: String): String = requiredField(fields, consumed, key)

        val prefix = "world.competition.${competitionId.value}"
        checkKnownCompetition(competitionId, prefix)

        val seasonYear = parseInt(field("$prefix.seasonYear"), "$prefix.seasonYear")
        val phase = parseEnum<CompetitionPhase>(field("$prefix.phase"), "$prefix.phase")
        val clubIds = parseClubIdList(field("$prefix.clubIds"), "$prefix.clubIds")

        val divisionCount = parseCount(field("$prefix.division.count"), "$prefix.division.count")
        val divisionClubIds = (0 until divisionCount).map { index ->
            val key = "$prefix.division.$index"
            parseClubIdList(field(key), key)
        }

        val playoffEntrants = parseClubIdList(
            field("$prefix.playoffEntrants"), "$prefix.playoffEntrants",
        )
        val regularSeasonChampionClubId = parseNullableClubId(
            field("$prefix.regularSeasonChampionClubId"),
            "$prefix.regularSeasonChampionClubId",
        )
        val playoffWinnerClubId = parseNullableClubId(
            field("$prefix.playoffWinnerClubId"), "$prefix.playoffWinnerClubId",
        )
        val championClubId = parseNullableClubId(
            field("$prefix.championClubId"), "$prefix.championClubId",
        )
        val endProcessed = parseBool(field("$prefix.endProcessed"), "$prefix.endProcessed")
        val totalPrizePaidEur = parseLong(
            field("$prefix.totalPrizePaidEur"), "$prefix.totalPrizePaidEur",
        )

        val matchCount = parseCount(field("$prefix.match.count"), "$prefix.match.count")
        val matches = (0 until matchCount).map { index ->
            readMatch(fields, consumed, "$prefix.match.$index")
        }

        val competition = CompetitionSeasonState(
            competitionId = competitionId,
            seasonYear = seasonYear,
            clubIds = clubIds,
            divisionClubIds = divisionClubIds,
            phase = phase,
            matches = matches,
            playoffEntrants = playoffEntrants,
            regularSeasonChampionClubId = regularSeasonChampionClubId,
            playoffWinnerClubId = playoffWinnerClubId,
            championClubId = championClubId,
            endProcessed = endProcessed,
            totalPrizePaidEur = totalPrizePaidEur,
        )

        // Tabela gravada precisa ser exatamente a derivada dos resultados:
        // checksum válido não salva tabela adulterada/inconsistente.
        val standingsCount = parseCount(
            field("$prefix.standings.count"), "$prefix.standings.count",
        )
        val storedStandings = (0 until standingsCount).map { index ->
            val key = "$prefix.standings.$index"
            parseStandingRow(field(key), key)
        }
        val recomputed = try {
            derivedStandings(competition)
        } catch (e: IllegalArgumentException) {
            fail(
                SaveError.Malformed(
                    "resultados da competição ${competitionId.value} não produzem " +
                        "tabela válida: ${e.message}",
                ),
            )
        }
        if (storedStandings != recomputed) {
            fail(
                SaveError.Malformed(
                    "tabela gravada da competição ${competitionId.value} diverge " +
                        "do recálculo a partir dos resultados",
                ),
            )
        }
        return competition
    }

    private fun readMatch(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
        prefix: String,
    ): ScheduledMatch {
        fun field(key: String): String = requiredField(fields, consumed, key)

        val tieIdRaw = field("$prefix.tieId")
        val outcomeRaw = field("$prefix.outcome")
        return ScheduledMatch(
            id = decodeText(field("$prefix.id"), "$prefix.id"),
            competitionId = CompetitionId(
                parsePositiveLong(field("$prefix.competitionId"), "$prefix.competitionId"),
            ),
            seasonYear = parseInt(field("$prefix.seasonYear"), "$prefix.seasonYear"),
            stage = parseEnum<MatchStage>(field("$prefix.stage"), "$prefix.stage"),
            round = parseInt(field("$prefix.round"), "$prefix.round"),
            date = parseDate(field("$prefix.date"), "$prefix.date"),
            homeClubId = ClubId(
                parsePositiveLong(field("$prefix.homeClubId"), "$prefix.homeClubId"),
            ),
            awayClubId = ClubId(
                parsePositiveLong(field("$prefix.awayClubId"), "$prefix.awayClubId"),
            ),
            leg = parseInt(field("$prefix.leg"), "$prefix.leg"),
            tieId = if (tieIdRaw == "-") null else decodeText(tieIdRaw, "$prefix.tieId"),
            homeSeed = parseNullableSeed(field("$prefix.homeSeed"), "$prefix.homeSeed"),
            awaySeed = parseNullableSeed(field("$prefix.awaySeed"), "$prefix.awaySeed"),
            outcome = if (outcomeRaw == "-") {
                null
            } else {
                parseOutcome(outcomeRaw, "$prefix.outcome")
            },
        )
    }

    private fun readMemberships(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
        prefix: String,
    ): Map<CompetitionId, List<ClubId>> {
        val count = parseCount(
            requiredField(fields, consumed, "$prefix.count"), "$prefix.count",
        )
        val ids = collectIds(fields, prefix)
        if (ids.size != count) {
            fail(
                SaveError.Malformed(
                    "$prefix.count=$count mas há ${ids.size} competições no payload",
                ),
            )
        }
        val memberships = mutableMapOf<CompetitionId, List<ClubId>>()
        for (id in ids) {
            val competitionId = CompetitionId(id)
            checkKnownCompetition(competitionId, "$prefix.$id")
            val key = "$prefix.$id"
            memberships[competitionId] = parseClubIdList(
                requiredField(fields, consumed, key), key,
            )
        }
        return memberships
    }

    private fun checkKnownCompetition(competitionId: CompetitionId, field: String) {
        if (CompetitionDefinitions.byId(competitionId) == null) {
            fail(
                SaveError.Malformed(
                    "$field: competição desconhecida ${competitionId.value} " +
                        "(sem definição em CompetitionDefinitions)",
                ),
            )
        }
    }

    /** IDs presentes nas chaves `<prefixo>.<id>.<campo>`, ordenados. */
    private fun collectIds(fields: Map<String, String>, prefix: String): List<Long> {
        val prefixDot = "$prefix."
        val ids = HashSet<Long>()
        for (key in fields.keys) {
            if (!key.startsWith(prefixDot)) continue
            val restStart = prefixDot.length
            if (key.length == restStart + 5 && key.startsWith("count", restStart)) {
                continue
            }
            var idEnd = key.indexOf('.', restStart)
            if (idEnd < 0) idEnd = key.length
            val id = parseLongRangeOrNull(key, restStart, idEnd)
                ?: fail(SaveError.Malformed("ID ilegível na chave: $key"))
            if (id <= 0L) {
                fail(SaveError.OutOfBounds(key, key.substring(restStart, idEnd)))
            }
            ids += id
        }
        return ids.sorted()
    }

    /** `substring(start, end).toLongOrNull()` sem materializar a substring. */
    private fun parseLongRangeOrNull(text: String, start: Int, end: Int): Long? {
        if (start >= end) return null
        var index = start
        var negative = false
        when (text[index]) {
            '-' -> {
                negative = true
                index++
            }
            '+' -> index++
        }
        if (index >= end) return null
        var result = 0L
        while (index < end) {
            val ch = text[index]
            if (ch !in '0'..'9') return null
            val digit = ch - '0'
            if (result < (Long.MIN_VALUE + digit) / 10) return null
            result = result * 10 - digit
            index++
        }
        if (!negative) {
            if (result == Long.MIN_VALUE) return null
            result = -result
        }
        return result
    }

    private fun parseStats(raw: String, field: String, isV3: Boolean): SeasonStats {
        val parts = raw.split(",")
        val expected = if (isV3) 10 else 7
        if (parts.size != expected) {
            fail(
                SaveError.Malformed(
                    "$field deve ter $expected números, veio ${parts.size}",
                ),
            )
        }
        val values = parts.map { parseInt(it, field) }
        return if (isV3) {
            SeasonStats(
                appearances = values[0],
                starts = values[1],
                goals = values[2],
                assists = values[3],
                minutesPlayed = values[4],
                yellowCards = values[5],
                redCards = values[6],
                cleanSheets = values[7],
                ratingMilliTotal = values[8],
                ratedAppearances = values[9],
            )
        } else {
            SeasonStats(
                appearances = values[0],
                goals = values[1],
                assists = values[2],
                minutesPlayed = values[3],
                yellowCards = values[4],
                redCards = values[5],
                cleanSheets = values[6],
            )
        }
    }

    private fun parseOutcome(raw: String, field: String): MatchOutcome {
        val parts = raw.split(",")
        if (parts.size != 14) {
            fail(SaveError.Malformed("$field deve ter 14 números, veio ${parts.size}"))
        }
        val values = parts.map { parseLong(it, field) }
        fun intAt(index: Int): Int {
            val value = values[index]
            if (value < Int.MIN_VALUE.toLong() || value > Int.MAX_VALUE.toLong()) {
                fail(SaveError.OutOfBounds(field, value.toString()))
            }
            return value.toInt()
        }
        val penaltyWinnerRaw = values[6]
        return MatchOutcome(
            homeGoals = intAt(0),
            awayGoals = intAt(1),
            homeYellowCards = intAt(2),
            homeRedCards = intAt(3),
            awayYellowCards = intAt(4),
            awayRedCards = intAt(5),
            penaltyWinnerClubId = when {
                penaltyWinnerRaw == -1L -> null
                penaltyWinnerRaw > 0L -> ClubId(penaltyWinnerRaw)
                else -> fail(SaveError.OutOfBounds(field, penaltyWinnerRaw.toString()))
            },
            homeXgMilli = intAt(7),
            awayXgMilli = intAt(8),
            homeShots = intAt(9),
            awayShots = intAt(10),
            homeShotsOnTarget = intAt(11),
            awayShotsOnTarget = intAt(12),
            homePossessionTenths = intAt(13),
        )
    }

    private fun parseStandingRow(raw: String, field: String): StandingRow {
        val parts = raw.split(",")
        if (parts.size != 10) {
            fail(SaveError.Malformed("$field deve ter 10 números, veio ${parts.size}"))
        }
        return StandingRow(
            position = parseInt(parts[0], field),
            clubId = ClubId(parsePositiveLong(parts[1], field)),
            played = parseInt(parts[2], field),
            won = parseInt(parts[3], field),
            drawn = parseInt(parts[4], field),
            lost = parseInt(parts[5], field),
            goalsFor = parseInt(parts[6], field),
            goalsAgainst = parseInt(parts[7], field),
            points = parseInt(parts[8], field),
            fairPlayPoints = parseInt(parts[9], field),
        )
    }

    private fun parseClubIdList(raw: String, field: String): List<ClubId> {
        if (raw.isEmpty()) return emptyList()
        return raw.split(",").map { part -> ClubId(parsePositiveLong(part, field)) }
    }

    private fun parseNullableClubId(raw: String, field: String): ClubId? {
        val value = parseLong(raw, field)
        return when {
            value == -1L -> null
            value > 0L -> ClubId(value)
            else -> fail(SaveError.OutOfBounds(field, raw))
        }
    }

    /** Texto opcional gravado por [nullableText]: `-` = null. */
    private fun parseNullableText(raw: String, field: String): String? =
        if (raw == "-") null else decodeText(raw, field)

    /** Long opcional gravado por [nullableLongText]: MIN_VALUE = null. */
    private fun parseNullableLong(raw: String, field: String): Long? {
        val value = parseLong(raw, field)
        return if (value == Long.MIN_VALUE) null else value
    }

    /**
     * Int opcional com -1 = null. Só usado em campo cuja faixa válida
     * não contém -1 (posição, minutos, nível, confiança mínima); valor
     * fora da faixa é recusado pelo invariante do data class.
     */
    private fun parseNullableInt(raw: String, field: String): Int? {
        val value = parseInt(raw, field)
        return if (value == -1) null else value
    }

    private fun parseNullablePlayerId(raw: String, field: String): PlayerId? {
        val value = parseLong(raw, field)
        return when {
            value == -1L -> null
            value > 0L -> PlayerId(value)
            else -> fail(SaveError.OutOfBounds(field, raw))
        }
    }

    private fun parseNullableCompetitionId(
        raw: String,
        field: String,
    ): CompetitionId? {
        val value = parseLong(raw, field)
        return when {
            value == -1L -> null
            value > 0L -> CompetitionId(value)
            else -> fail(SaveError.OutOfBounds(field, raw))
        }
    }

    /** Efeito de decisão gravado por [messageEffectCsv]. */
    private fun parseMessageEffect(raw: String, field: String): MessageEffect {
        val parts = raw.split(",")
        if (parts.size != 6) {
            fail(SaveError.Malformed("$field deve ter 6 campos, veio ${parts.size}"))
        }
        return MessageEffect(
            kind = parseEnum<MessageEffectKind>(parts[0], field),
            delta = parseInt(parts[1], field),
            playerId = parseNullablePlayerId(parts[2], field),
            clubId = parseNullableClubId(parts[3], field),
            minutesPerMatch = parseNullableInt(parts[4], field),
            offerId = parseNullableText(parts[5], field),
        )
    }

    private fun parseNullableSeed(raw: String, field: String): Int? {
        val value = parseInt(raw, field)
        return when {
            value == -1 -> null
            value >= 1 -> value
            else -> fail(SaveError.OutOfBounds(field, raw))
        }
    }

    private fun parseBool(raw: String, field: String): Boolean = when (raw) {
        "0" -> false
        "1" -> true
        else -> fail(SaveError.Malformed("$field: booleano deve ser 0 ou 1, veio '$raw'"))
    }

    private fun parseYearSet(raw: String, field: String): Set<Int> {
        if (raw.isEmpty()) return emptySet()
        val years = raw.split(",").map { parseInt(it, field) }
        if (years.distinct().size != years.size) {
            fail(SaveError.Malformed("$field com anos duplicados"))
        }
        return years.toSet()
    }

    /** Data no formato gravado `yyyy-MM-dd` (o `toString` de [GameDate]). */
    private fun parseDate(raw: String, field: String): GameDate {
        val parts = raw.split("-")
        if (parts.size != 3 ||
            parts[0].length != 4 || parts[1].length != 2 || parts[2].length != 2
        ) {
            fail(SaveError.Malformed("$field: data fora do formato yyyy-MM-dd: '$raw'"))
        }
        val year = parseInt(parts[0], field)
        val month = parseInt(parts[1], field)
        val day = parseInt(parts[2], field)
        return try {
            GameDate(year, month, day)
        } catch (e: IllegalArgumentException) {
            fail(SaveError.OutOfBounds(field, raw))
        }
    }

    private val enumByNameCache =
        java.util.concurrent.ConcurrentHashMap<String, Map<String, Enum<*>>>()

    private inline fun <reified T : Enum<T>> parseEnum(raw: String, field: String): T {
        // enumValues<T>() copia o array e varre linear a cada chamada;
        // o mapa nome->valor é montado uma vez por enum.
        val className = T::class.java.name
        var byName = enumByNameCache[className]
        if (byName == null) {
            byName = enumValues<T>().associateBy { it.name }
            enumByNameCache.putIfAbsent(className, byName)
        }
        @Suppress("UNCHECKED_CAST")
        return byName[raw] as T?
            ?: fail(SaveError.Malformed("$field: valor desconhecido: '$raw'"))
    }

    // ------------------------------------------------- desenvolvimento v4

    private fun attributesCsv(attributes: PlayerAttributes): String {
        val t = attributes.technical
        val p = attributes.physical
        val m = attributes.mental
        val g = attributes.goalkeeper
        val values = mutableListOf(
            t.finishing, t.passing, t.dribbling, t.tackling, t.heading,
            t.crossing, t.technique,
            p.pace, p.stamina, p.strength, p.agility, p.jumping,
            m.vision, m.positioning, m.composure, m.workRate, m.leadership,
            m.decisionMaking,
        )
        if (g == null) {
            values += listOf(-1, -1, -1, -1, -1)
        } else {
            values += listOf(g.reflexes, g.handling, g.aerialReach, g.oneOnOne, g.distribution)
        }
        return values.joinToString(",")
    }

    private fun parseAttributes(raw: String, field: String): PlayerAttributes {
        val parts = raw.split(",")
        if (parts.size != 23) {
            fail(SaveError.Malformed("$field deve ter 23 atributos, veio ${parts.size}"))
        }
        val v = parts.map { parseInt(it, field) }
        val goalkeeperValues = v.subList(18, 23)
        val goalkeeper = when {
            goalkeeperValues.all { it == -1 } -> null
            goalkeeperValues.any { it == -1 } ->
                fail(SaveError.Malformed("$field: bloco de goleiro parcial"))
            else -> GoalkeeperAttributes(
                reflexes = goalkeeperValues[0],
                handling = goalkeeperValues[1],
                aerialReach = goalkeeperValues[2],
                oneOnOne = goalkeeperValues[3],
                distribution = goalkeeperValues[4],
            )
        }
        return PlayerAttributes(
            technical = TechnicalAttributes(v[0], v[1], v[2], v[3], v[4], v[5], v[6]),
            physical = PhysicalAttributes(v[7], v[8], v[9], v[10], v[11]),
            mental = MentalAttributes(v[12], v[13], v[14], v[15], v[16], v[17]),
            goalkeeper = goalkeeper,
        )
    }

    private fun estimateMapCsv(map: Map<String, EstimateRange>): String =
        map.entries.sortedBy { it.key }.joinToString(";") { (key, range) ->
            "${encodeText(key)},${range.low},${range.high}"
        }

    private fun parseEstimateMap(raw: String, field: String): Map<String, EstimateRange> {
        if (raw.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, EstimateRange>()
        for (entry in raw.split(";")) {
            val parts = entry.split(",")
            if (parts.size != 3) fail(SaveError.Malformed("$field: estimativa malformada"))
            val key = decodeText(parts[0], field)
            if (result.put(
                    key,
                    EstimateRange(parseInt(parts[1], field), parseInt(parts[2], field)),
                ) != null
            ) {
                fail(SaveError.Malformed("$field: atributo duplicado $key"))
            }
        }
        return result
    }

    private fun buildDevelopmentLines(state: CareerState, lines: LineSink) {
        val generated = state.generatedPlayers.values.sortedBy { it.id.value }
        lines += "generatedPlayer.count=${generated.size}"
        for (player in generated) {
            val prefix = "generatedPlayer.${player.id.value}"
            lines += "$prefix.name=${encodeText(player.name)}"
            lines += "$prefix.age=${player.age}"
            lines += "$prefix.nationalityCode=${encodeText(player.nationalityCode)}"
            lines += "$prefix.clubId=${player.clubId?.value ?: -1L}"
            lines += "$prefix.primaryPosition=${player.primaryPosition.name}"
            lines += "$prefix.secondaryPositions=" +
                player.secondaryPositions.map { it.name }.sorted().joinToString(",")
            lines += "$prefix.overall=${player.overall}"
            lines += "$prefix.potential=${player.potential}"
            lines += "$prefix.marketValueEur=${player.marketValueEur}"
            lines += "$prefix.weeklyWageEur=${player.weeklyWageEur}"
            lines += "$prefix.attributes=${attributesCsv(player.attributes)}"
        }

        val development = state.development
        lines += "development.lastProcessedEpochDay=${development.lastProcessedEpochDay}"
        lines += "development.processedTrainingWeeks=" +
            development.processedTrainingWeeks.sorted().joinToString(",") { encodeText(it) }
        lines += "development.processedAcademyIntakes=" +
            development.processedAcademyIntakes.sorted().joinToString(",") { encodeText(it) }
        lines += "development.currentWeekStartEpochDay=" +
            development.currentWeekStartEpochDay
        fun minutesCsv(minutes: Map<PlayerId, Int>): String =
            minutes.entries.sortedBy { it.key.value }
                .joinToString(",") { "${it.key.value}:${it.value}" }
        lines += "development.currentWeekMinutes=" +
            minutesCsv(development.currentWeekMinutes)
        lines += "development.recentWeekMinutes.count=" +
            development.recentWeekMinutes.size
        for ((index, minutes) in development.recentWeekMinutes.withIndex()) {
            lines += "development.recentWeekMinutes.$index=" + minutesCsv(minutes)
        }

        val plans = development.trainingPlans.values.sortedBy { it.clubId.value }
        lines += "development.trainingPlan.count=${plans.size}"
        for ((index, plan) in plans.withIndex()) {
            val prefix = "development.trainingPlan.$index"
            lines += "$prefix.clubId=${plan.clubId.value}"
            lines += "$prefix.weekStartEpochDay=${plan.weekStartEpochDay}"
            lines += "$prefix.collectiveFocus=${plan.collectiveFocus.name}"
            lines += "$prefix.intensity=${plan.intensity.name}"
            lines += "$prefix.presetId=${encodeText(plan.presetId)}"
            lines += "$prefix.preparedByAssistant=${if (plan.preparedByAssistant) 1 else 0}"
            lines += "$prefix.individual.count=${plan.individualFocuses.size}"
            for ((focusIndex, focus) in plan.individualFocuses.withIndex()) {
                lines += "$prefix.individual.$focusIndex=" +
                    "${focus.playerId.value},${focus.focus.name},${focus.intensityOffset}"
            }
        }

        lines += "development.trainingReport.count=${development.trainingReports.size}"
        for ((index, report) in development.trainingReports.withIndex()) {
            val prefix = "development.trainingReport.$index"
            lines += "$prefix.clubId=${report.clubId.value}"
            lines += "$prefix.weekStartEpochDay=${report.weekStartEpochDay}"
            lines += "$prefix.summary=${encodeText(report.summary)}"
            lines += "$prefix.entry.count=${report.entries.size}"
            for ((entryIndex, entry) in report.entries.withIndex()) {
                lines += "$prefix.entry.$entryIndex=" + listOf(
                    entry.playerId.value.toString(),
                    entry.overallBefore.toString(),
                    entry.overallAfter.toString(),
                    entry.fatigueBefore.toString(),
                    entry.fatigueAfter.toString(),
                    entry.loadPoints.toString(),
                    entry.flags.map { it.name }.sorted().joinToString("+"),
                    encodeText(entry.reason),
                ).joinToString(",")
            }
        }

        val developmentClubs = development.clubs.values.sortedBy { it.clubId.value }
        lines += "development.club.count=${developmentClubs.size}"
        for ((index, club) in developmentClubs.withIndex()) {
            lines += "development.club.$index=" + listOf(
                club.clubId.value,
                club.academyLevel,
                club.trainingFacilitiesLevel,
                club.assistantQuality,
                club.youthCoachQuality,
                club.fitnessCoachQuality,
                club.academyInvestmentWeeklyEur,
                club.lastAcademyIntakeSeasonYear,
            ).joinToString(",")
        }

        val academy = development.academy
        lines += "development.academy.nextGeneratedSequence=${academy.nextGeneratedSequence}"
        val youth = academy.youth.values.sortedBy { it.playerId.value }
        lines += "development.academy.youth.count=${youth.size}"
        for ((index, player) in youth.withIndex()) {
            lines += "development.academy.youth.$index=" + listOf(
                player.playerId.value.toString(),
                player.academyClubId.value.toString(),
                player.intakeSeasonYear.toString(),
                player.origin.name,
                player.status.name,
                player.estimatedPotentialLow.toString(),
                player.estimatedPotentialHigh.toString(),
                player.careerExpectation.toString(),
                player.professionalMinutes.toString(),
                player.developmentScoreMilli.toString(),
                player.promotedEpochDay.toString(),
            ).joinToString(",")
        }
        lines += "development.academy.intake.count=${academy.intakes.size}"
        for ((index, intake) in academy.intakes.withIndex()) {
            val prefix = "development.academy.intake.$index"
            lines += "$prefix.clubId=${intake.clubId.value}"
            lines += "$prefix.seasonYear=${intake.seasonYear}"
            lines += "$prefix.playerIds=" +
                intake.playerIds.joinToString(",") { it.value.toString() }
            lines += "$prefix.counts=" +
                "${intake.generatedCount},${intake.promotedCount},${intake.releasedCount}"
        }

        val scouting = development.scouting
        lines += "development.scouting.nextScoutSequence=${scouting.nextScoutSequence}"
        lines += "development.scouting.nextMissionSequence=${scouting.nextMissionSequence}"
        lines += "development.scouting.nextReportSequence=${scouting.nextReportSequence}"
        val scouts = scouting.scouts.values.sortedBy { it.scoutId }
        lines += "development.scouting.scout.count=${scouts.size}"
        for ((index, scout) in scouts.withIndex()) {
            val prefix = "development.scouting.scout.$index"
            lines += "$prefix.scoutId=${encodeText(scout.scoutId)}"
            lines += "$prefix.clubId=${scout.clubId.value}"
            lines += "$prefix.name=${encodeText(scout.name)}"
            lines += "$prefix.level=${scout.level}"
            lines += "$prefix.specialty=${scout.specialty.name}"
            lines += "$prefix.regionCode=${encodeText(scout.regionCode)}"
            lines += "$prefix.weeklyWageEur=${scout.weeklyWageEur}"
            lines += "$prefix.contractUntilSeasonYear=${scout.contractUntilSeasonYear}"
        }
        val missions = scouting.missions.values.sortedBy { it.missionId }
        lines += "development.scouting.mission.count=${missions.size}"
        for ((index, mission) in missions.withIndex()) {
            val prefix = "development.scouting.mission.$index"
            lines += "$prefix.missionId=${encodeText(mission.missionId)}"
            lines += "$prefix.clubId=${mission.clubId.value}"
            lines += "$prefix.scoutId=${encodeText(mission.scoutId)}"
            lines += "$prefix.regionCode=${encodeText(mission.regionCode)}"
            lines += "$prefix.position=${mission.position?.name ?: "-"}"
            lines += "$prefix.specialty=${mission.specialty.name}"
            lines += "$prefix.startedEpochDay=${mission.startedEpochDay}"
            lines += "$prefix.endsEpochDay=${mission.endsEpochDay}"
            lines += "$prefix.targetPlayerIds=" +
                mission.targetPlayerIds.joinToString(",") { it.value.toString() }
            lines += "$prefix.completed=${if (mission.completed) 1 else 0}"
        }
        val knowledge = scouting.knowledge.values.sortedWith(
            compareBy<PlayerKnowledgeState> { it.clubId.value }.thenBy { it.playerId.value },
        )
        lines += "development.scouting.knowledge.count=${knowledge.size}"
        for ((index, item) in knowledge.withIndex()) {
            val prefix = "development.scouting.knowledge.$index"
            lines += "$prefix.clubId=${item.clubId.value}"
            lines += "$prefix.playerId=${item.playerId.value}"
            lines += "$prefix.knowledgeMilli=${item.knowledgeMilli}"
            lines += "$prefix.observations=${item.observations}"
            lines += "$prefix.lastObservedEpochDay=${item.lastObservedEpochDay}"
            lines += "$prefix.estimatedPotential=" +
                "${item.estimatedPotential.low},${item.estimatedPotential.high}"
            lines += "$prefix.estimatedAttributes=${estimateMapCsv(item.estimatedAttributes)}"
            lines += "$prefix.confidence=${item.confidence}"
            lines += "$prefix.presetFit=${item.presetFit ?: -1}"
        }
        lines += "development.scouting.report.count=${scouting.reports.size}"
        for ((index, report) in scouting.reports.withIndex()) {
            val prefix = "development.scouting.report.$index"
            lines += "$prefix.reportId=${encodeText(report.reportId)}"
            lines += "$prefix.clubId=${report.clubId.value}"
            lines += "$prefix.playerId=${report.playerId.value}"
            lines += "$prefix.scoutId=${encodeText(report.scoutId)}"
            lines += "$prefix.createdEpochDay=${report.createdEpochDay}"
            lines += "$prefix.overall=${report.overall}"
            lines += "$prefix.estimatedPotential=" +
                "${report.estimatedPotential.low},${report.estimatedPotential.high}"
            lines += "$prefix.estimatedAttributes=${estimateMapCsv(report.estimatedAttributes)}"
            lines += "$prefix.confidence=${report.confidence}"
            lines += "$prefix.presetFit=${report.presetFit}"
            lines += "$prefix.recommendation=${report.recommendation.name}"
            lines += "$prefix.summary=${encodeText(report.summary)}"
        }
        val shortlist = scouting.shortlist.values.sortedWith(
            compareBy<ShortlistEntryState> { it.clubId.value }.thenBy { it.playerId.value },
        )
        lines += "development.scouting.shortlist.count=${shortlist.size}"
        for ((index, entry) in shortlist.withIndex()) {
            val prefix = "development.scouting.shortlist.$index"
            lines += "$prefix.clubId=${entry.clubId.value}"
            lines += "$prefix.playerId=${entry.playerId.value}"
            lines += "$prefix.addedEpochDay=${entry.addedEpochDay}"
            lines += "$prefix.priority=${entry.priority}"
            lines += "$prefix.note=${encodeText(entry.note)}"
        }
    }

    // ------------------------------------------------------- gestão v5

    /** Booleano do formato: 1 = verdadeiro, 0 = falso. */
    private fun boolText(value: Boolean): String = if (value) "1" else "0"

    /** Texto opcional: `-` = null (hex de texto nunca é só `-`). */
    private fun nullableText(value: String?): String =
        value?.let { encodeText(it) } ?: "-"

    /**
     * Long opcional: [Long.MIN_VALUE] = null. Sentinela segura para
     * epochDay e valor final de objetivo (caixa pode ser negativa, dia
     * pode ser anterior a 1970), no mesmo padrão das parcelas do mercado.
     */
    private fun nullableLongText(value: Long?): String =
        (value ?: Long.MIN_VALUE).toString()

    /** Efeito de decisão em CSV: tipo,delta,jogador,clube,minutos,proposta. */
    private fun messageEffectCsv(effect: MessageEffect): String = listOf(
        effect.kind.name,
        effect.delta,
        effect.playerId?.value ?: -1L,
        effect.clubId?.value ?: -1L,
        effect.minutesPerMatch ?: -1,
        nullableText(effect.offerId),
    ).joinToString(",")

    /**
     * Estado de gestão inteiro (v5): diretorias, comissão, caixa de
     * entrada, histórico e mercado do treinador, reputação dinâmica,
     * marca de processamento e chaves de efeitos. Mapas/conjuntos saem
     * ordenados pela chave; listas saem na ordem do estado. Null é
     * sempre explícito (`-`, -1 ou [Long.MIN_VALUE], conforme o tipo).
     */
    private fun buildManagementLines(state: CareerState, lines: LineSink) {
        val management = state.management
        lines += "management.lastProcessedEpochDay=${management.lastProcessedEpochDay}"
        val effectKeys = management.processedEffectKeys.sorted()
        lines += "management.processedEffectKey.count=${effectKeys.size}"
        for ((index, key) in effectKeys.withIndex()) {
            lines += "management.processedEffectKey.$index=${encodeText(key)}"
        }
        val reputations = management.dynamicReputation.entries.sortedBy { it.key.value }
        lines += "management.dynamicReputation.count=${reputations.size}"
        for ((index, entry) in reputations.withIndex()) {
            lines += "management.dynamicReputation.$index=" +
                "${entry.key.value},${entry.value}"
        }

        val boards = management.boards.values.sortedBy { it.clubId.value }
        lines += "management.board.count=${boards.size}"
        for ((index, board) in boards.withIndex()) {
            val prefix = "management.board.$index"
            lines += "$prefix.clubId=${board.clubId.value}"
            lines += "$prefix.confidence=${board.confidence}"
            lines += "$prefix.patience=${board.patience}"
            lines += "$prefix.ambition=${board.ambition}"
            lines += "$prefix.fanSupport=${board.fanSupport}"
            lines += "$prefix.seasonYear=${board.seasonYear}"
            lines += "$prefix.lastEvaluationEpochDay=${board.lastEvaluationEpochDay}"
            lines += "$prefix.lastFinancialHealth=" +
                (board.lastFinancialHealth?.name ?: "-")
            lines += "$prefix.objective.count=${board.objectives.size}"
            for ((objectiveIndex, objective) in board.objectives.withIndex()) {
                val objectivePrefix = "$prefix.objective.$objectiveIndex"
                lines += "$objectivePrefix.id=${encodeText(objective.id)}"
                lines += "$objectivePrefix.kind=${objective.kind.name}"
                lines += "$objectivePrefix.metric=${objective.metric.name}"
                lines += "$objectivePrefix.competitionId=" +
                    (objective.competitionId?.value ?: -1L)
                lines += "$objectivePrefix.title=${encodeText(objective.title)}"
                lines += "$objectivePrefix.description=" +
                    encodeText(objective.description)
                lines += "$objectivePrefix.targetValue=${objective.targetValue}"
                lines += "$objectivePrefix.stretchValue=${objective.stretchValue}"
                lines += "$objectivePrefix.weight=${objective.weight}"
                lines += "$objectivePrefix.seasonYear=${objective.seasonYear}"
                lines += "$objectivePrefix.createdEpochDay=${objective.createdEpochDay}"
                lines += "$objectivePrefix.deadlineEpochDay=${objective.deadlineEpochDay}"
                lines += "$objectivePrefix.status=${objective.status.name}"
                lines += "$objectivePrefix.finalValue=" +
                    nullableLongText(objective.finalValue)
                lines += "$objectivePrefix.resolvedEpochDay=" +
                    nullableLongText(objective.resolvedEpochDay)
                val consequence = objective.consequence
                lines += "$objectivePrefix.consequence=" + listOf(
                    consequence.budgetDeltaEurOnMet,
                    consequence.budgetDeltaEurOnExceeded,
                    consequence.budgetDeltaEurOnFailed,
                    consequence.patienceDeltaOnMet,
                    consequence.patienceDeltaOnExceeded,
                    consequence.patienceDeltaOnFailed,
                    consequence.reputationDeltaOnMet,
                    consequence.reputationDeltaOnExceeded,
                    consequence.reputationDeltaOnFailed,
                ).joinToString(",")
            }
            lines += "$prefix.confidenceHistory.count=${board.confidenceHistory.size}"
            for ((eventIndex, event) in board.confidenceHistory.withIndex()) {
                lines += "$prefix.confidenceHistory.$eventIndex=" + listOf(
                    encodeText(event.key),
                    encodeText(event.sourceKey),
                    event.epochDay,
                    event.cause.name,
                    encodeText(event.description),
                    event.confidenceBefore,
                    event.confidenceAfter,
                    event.patienceDelta,
                    event.fanSupportDelta,
                ).joinToString(",")
            }
            val interview = board.interview
            lines += "$prefix.interview.status=${interview.status.name}"
            lines += "$prefix.interview.context=${interview.context.name}"
            lines += "$prefix.interview.completedEpochDay=" +
                nullableLongText(interview.completedEpochDay)
            lines += "$prefix.interview.stateCompetitionId=" +
                (interview.stateCompetitionId?.value ?: -1L)
            lines += "$prefix.interview.answer.count=${interview.answers.size}"
            for ((answerIndex, answer) in interview.answers.withIndex()) {
                lines += "$prefix.interview.answer.$answerIndex=" +
                    "${encodeText(answer.questionId)},${encodeText(answer.optionId)}"
            }
            val pressure = board.pressure
            lines += "$prefix.pressure.level=${pressure.level.name}"
            lines += "$prefix.pressure.sinceEpochDay=${pressure.sinceEpochDay}"
            lines += "$prefix.pressure.ultimatumDeadlineEpochDay=" +
                nullableLongText(pressure.ultimatumDeadlineEpochDay)
            lines += "$prefix.pressure.ultimatumMinConfidence=" +
                (pressure.ultimatumMinConfidence ?: -1)
            lines += "$prefix.pressure.budgetRestrictionPercent=" +
                pressure.budgetRestrictionPercent
            lines += "$prefix.pressure.reason=${encodeText(pressure.reason)}"
            lines += "$prefix.processedEvaluationKey.count=" +
                board.processedEvaluationKeys.size
            for ((keyIndex, key) in board.processedEvaluationKeys.withIndex()) {
                lines += "$prefix.processedEvaluationKey.$keyIndex=${encodeText(key)}"
            }
        }

        val staff = management.staff
        lines += "management.staff.nextStaffSequence=${staff.nextStaffSequence}"
        lines += "management.staff.nextEffectSequence=${staff.nextEffectSequence}"
        val members = staff.members.values.sortedBy { it.id }
        lines += "management.staff.member.count=${members.size}"
        for ((index, member) in members.withIndex()) {
            val prefix = "management.staff.member.$index"
            lines += "$prefix.id=${encodeText(member.id)}"
            lines += "$prefix.clubId=${member.clubId.value}"
            lines += "$prefix.role=${member.role.name}"
            lines += "$prefix.name=${encodeText(member.name)}"
            lines += "$prefix.quality=${member.quality}"
            lines += "$prefix.specialty=${member.specialty.name}"
            lines += "$prefix.weeklyWageEur=${member.weeklyWageEur}"
            lines += "$prefix.contractStartSeasonYear=${member.contractStartSeasonYear}"
            lines += "$prefix.contractUntilSeasonYear=${member.contractUntilSeasonYear}"
            lines += "$prefix.hiredEpochDay=${member.hiredEpochDay}"
            lines += "$prefix.scoutLevel=${member.scoutLevel ?: -1}"
            lines += "$prefix.regionCode=${nullableText(member.regionCode)}"
        }
        val clubMemories = staff.clubMemory.values.sortedBy { it.clubId.value }
        lines += "management.staff.clubMemory.count=${clubMemories.size}"
        for ((index, memory) in clubMemories.withIndex()) {
            val prefix = "management.staff.clubMemory.$index"
            lines += "$prefix.clubId=${memory.clubId.value}"
            lines += "$prefix.lastCpuReviewEpochDay=${memory.lastCpuReviewEpochDay}"
            lines += "$prefix.lastCpuChangeEpochDay=${memory.lastCpuChangeEpochDay}"
            lines += "$prefix.cpuChangesSeasonYear=${memory.cpuChangesSeasonYear}"
            lines += "$prefix.cpuChangesInSeason=${memory.cpuChangesInSeason}"
            val lastChangeByRole = memory.lastChangeEpochDayByRole.entries
                .sortedBy { it.key.name }
            lines += "$prefix.lastChangeByRole.count=${lastChangeByRole.size}"
            for ((roleIndex, entry) in lastChangeByRole.withIndex()) {
                lines += "$prefix.lastChangeByRole.$roleIndex=" +
                    "${entry.key.name},${entry.value}"
            }
        }
        val inbox = management.inbox
        lines += "management.inbox.message.count=${inbox.messages.size}"
        for ((index, message) in inbox.messages.withIndex()) {
            val prefix = "management.inbox.message.$index"
            lines += "$prefix.sourceKey=${encodeText(message.sourceKey)}"
            lines += "$prefix.sourceKind=${message.sourceKind.name}"
            lines += "$prefix.title=${encodeText(message.title)}"
            lines += "$prefix.body=${encodeText(message.body)}"
            lines += "$prefix.createdEpochDay=${message.createdEpochDay}"
            lines += "$prefix.expiresEpochDay=${message.expiresEpochDay}"
            lines += "$prefix.priority=${message.priority.name}"
            lines += "$prefix.read=${boolText(message.read)}"
            lines += "$prefix.clubId=${message.clubId?.value ?: -1L}"
            lines += "$prefix.playerId=${message.playerId?.value ?: -1L}"
            lines += "$prefix.competitionId=${message.competitionId?.value ?: -1L}"
            lines += "$prefix.amountEur=${message.amountEur}"
            val decision = message.decision
            lines += "$prefix.decision.present=${boolText(decision != null)}"
            if (decision != null) {
                lines += "$prefix.decision.kind=${decision.kind.name}"
                lines += "$prefix.decision.expiresEpochDay=${decision.expiresEpochDay}"
                lines += "$prefix.decision.status=${decision.status.name}"
                lines += "$prefix.decision.chosenOptionId=" +
                    nullableText(decision.chosenOptionId)
                lines += "$prefix.decision.resolvedEpochDay=" +
                    nullableLongText(decision.resolvedEpochDay)
                lines += "$prefix.decision.option.count=${decision.options.size}"
                for ((optionIndex, option) in decision.options.withIndex()) {
                    val optionPrefix = "$prefix.decision.option.$optionIndex"
                    lines += "$optionPrefix.id=${encodeText(option.id)}"
                    lines += "$optionPrefix.label=${encodeText(option.label)}"
                    lines += "$optionPrefix.effect.count=${option.effects.size}"
                    for ((effectIndex, effect) in option.effects.withIndex()) {
                        lines += "$optionPrefix.effect.$effectIndex=" +
                            messageEffectCsv(effect)
                    }
                }
                lines += "$prefix.decision.ignoredEffect.count=" +
                    decision.ignoredEffects.size
                for ((effectIndex, effect) in decision.ignoredEffects.withIndex()) {
                    lines += "$prefix.decision.ignoredEffect.$effectIndex=" +
                        messageEffectCsv(effect)
                }
            }
        }
        val inboxKeys = inbox.processedSourceKeys.sorted()
        lines += "management.inbox.processedSourceKey.count=${inboxKeys.size}"
        for ((index, key) in inboxKeys.withIndex()) {
            lines += "management.inbox.processedSourceKey.$index=${encodeText(key)}"
        }
        val history = management.managerHistory
        lines += "management.managerHistory.present=${boolText(history != null)}"
        if (history != null) {
            val prefix = "management.managerHistory"
            lines += "$prefix.identity.managerId=" +
                encodeText(history.identity.managerId)
            lines += "$prefix.identity.name=${encodeText(history.identity.name)}"
            lines += "$prefix.identity.nationalityCode=" +
                encodeText(history.identity.nationalityCode)
            lines += "$prefix.identity.birthEpochDay=" +
                nullableLongText(history.identity.birthEpochDay)
            lines += "$prefix.reputation=${history.reputation}"
            lines += "$prefix.tenure.count=${history.tenures.size}"
            for ((index, tenure) in history.tenures.withIndex()) {
                lines += "$prefix.tenure.$index=" + listOf(
                    tenure.clubId.value,
                    encodeText(tenure.clubName),
                    tenure.startedEpochDay,
                    nullableLongText(tenure.endedEpochDay),
                    tenure.endReason.name,
                ).joinToString(",")
            }
            lines += "$prefix.season.count=${history.seasons.size}"
            for ((index, season) in history.seasons.withIndex()) {
                val seasonPrefix = "$prefix.season.$index"
                lines += "$seasonPrefix.key=${encodeText(season.key)}"
                lines += "$seasonPrefix.seasonYear=${season.seasonYear}"
                lines += "$seasonPrefix.clubId=${season.clubId.value}"
                lines += "$seasonPrefix.clubName=${encodeText(season.clubName)}"
                lines += "$seasonPrefix.competitionId=" +
                    (season.competitionId?.value ?: -1L)
                lines += "$seasonPrefix.competitionName=" +
                    encodeText(season.competitionName)
                lines += "$seasonPrefix.finalPosition=${season.finalPosition ?: -1}"
                lines += "$seasonPrefix.clubCount=${season.clubCount ?: -1}"
                lines += "$seasonPrefix.champion=${boolText(season.champion)}"
                lines += "$seasonPrefix.playoffWinner=${boolText(season.playoffWinner)}"
                lines += "$seasonPrefix.promoted=${boolText(season.promoted)}"
                lines += "$seasonPrefix.relegated=${boolText(season.relegated)}"
                lines += "$seasonPrefix.record=" + listOf(
                    season.matches,
                    season.wins,
                    season.draws,
                    season.losses,
                    season.goalsFor,
                    season.goalsAgainst,
                ).joinToString(",")
            }
            lines += "$prefix.award.count=${history.awards.size}"
            for ((index, award) in history.awards.withIndex()) {
                lines += "$prefix.award.$index=" + listOf(
                    encodeText(award.key),
                    award.seasonYear,
                    encodeText(award.title),
                    award.epochDay,
                    award.clubId?.value ?: -1L,
                ).joinToString(",")
            }
            lines += "$prefix.record.count=${history.records.size}"
            for ((index, record) in history.records.withIndex()) {
                lines += "$prefix.record.$index=" + listOf(
                    encodeText(record.key),
                    encodeText(record.label),
                    record.value,
                    record.epochDay,
                    record.clubId?.value ?: -1L,
                    encodeText(record.detail),
                ).joinToString(",")
            }
            val matchKeys = history.processedMatchKeys.sorted()
            lines += "$prefix.processedMatchKey.count=${matchKeys.size}"
            for ((index, key) in matchKeys.withIndex()) {
                lines += "$prefix.processedMatchKey.$index=${encodeText(key)}"
            }
            val countedKeys = history.countedSeasonKeys.sorted()
            lines += "$prefix.countedSeasonKey.count=${countedKeys.size}"
            for ((index, key) in countedKeys.withIndex()) {
                lines += "$prefix.countedSeasonKey.$index=${encodeText(key)}"
            }
            lines += "$prefix.totals=" + listOf(
                history.totalMatches,
                history.totalWins,
                history.totalDraws,
                history.totalLosses,
                history.totalGoalsFor,
                history.totalGoalsAgainst,
            ).joinToString(",")
        }

        val managerMarket = management.managerMarket
        lines += "management.managerMarket.present=${boolText(managerMarket != null)}"
        if (managerMarket != null) {
            val prefix = "management.managerMarket"
            lines += "$prefix.userManagerId=${encodeText(managerMarket.userManagerId)}"
            lines += "$prefix.userClubId=${managerMarket.userClubId?.value ?: -1L}"
            lines += "$prefix.userUnemployedSinceEpochDay=" +
                nullableLongText(managerMarket.userUnemployedSinceEpochDay)
            lines += "$prefix.lastProcessedEpochDay=" +
                managerMarket.lastProcessedEpochDay
            lines += "$prefix.club.count=${managerMarket.clubs.size}"
            for ((index, club) in managerMarket.clubs.withIndex()) {
                lines += "$prefix.club.$index=" + listOf(
                    club.clubId.value,
                    encodeText(club.clubName),
                    club.clubReputation,
                    club.leagueTier,
                    nullableText(club.managerId),
                    nullableLongText(club.vacancySinceEpochDay),
                    nullableLongText(club.lastManagerChangeEpochDay),
                ).joinToString(",")
            }
            lines += "$prefix.cpuManager.count=${managerMarket.cpuManagers.size}"
            for ((index, cpu) in managerMarket.cpuManagers.withIndex()) {
                lines += "$prefix.cpuManager.$index=" + listOf(
                    encodeText(cpu.managerId),
                    encodeText(cpu.name),
                    cpu.reputation,
                    cpu.currentClubId?.value ?: -1L,
                    nullableLongText(cpu.unemployedSinceEpochDay),
                ).joinToString(",")
            }
            lines += "$prefix.userOffer.count=${managerMarket.userOffers.size}"
            for ((index, offer) in managerMarket.userOffers.withIndex()) {
                val offerPrefix = "$prefix.userOffer.$index"
                lines += "$offerPrefix.id=${encodeText(offer.id)}"
                lines += "$offerPrefix.clubId=${offer.clubId.value}"
                lines += "$offerPrefix.clubName=${encodeText(offer.clubName)}"
                lines += "$offerPrefix.offeredEpochDay=${offer.offeredEpochDay}"
                lines += "$offerPrefix.expiresEpochDay=${offer.expiresEpochDay}"
                lines += "$offerPrefix.weeklySalaryEur=${offer.weeklySalaryEur}"
                lines += "$offerPrefix.contractYears=${offer.contractYears}"
                lines += "$offerPrefix.objective=${offer.objective.name}"
                lines += "$offerPrefix.objectiveSummary=" +
                    encodeText(offer.objectiveSummary)
                lines += "$offerPrefix.clubReputation=${offer.clubReputation}"
                lines += "$offerPrefix.status=${offer.status.name}"
                lines += "$offerPrefix.decidedEpochDay=" +
                    nullableLongText(offer.decidedEpochDay)
            }
        }
    }

    private fun readGeneratedPlayers(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): Map<PlayerId, PlayerBase> {
        fun field(key: String): String = requiredField(fields, consumed, key)
        val count = parseCount(field("generatedPlayer.count"), "generatedPlayer.count")
        val ids = collectIds(fields, "generatedPlayer")
        if (ids.size != count) {
            fail(SaveError.Malformed("generatedPlayer.count=$count mas há ${ids.size}"))
        }
        return ids.associate { id ->
            val prefix = "generatedPlayer.$id"
            val clubRaw = parseLong(field("$prefix.clubId"), "$prefix.clubId")
            val secondaryRaw = field("$prefix.secondaryPositions")
            val player = PlayerBase(
                id = PlayerId(id),
                name = decodeText(field("$prefix.name"), "$prefix.name"),
                age = parseInt(field("$prefix.age"), "$prefix.age"),
                nationalityCode = decodeText(
                    field("$prefix.nationalityCode"), "$prefix.nationalityCode",
                ),
                clubId = if (clubRaw == -1L) null else ClubId(clubRaw),
                primaryPosition = parseEnum<Position>(
                    field("$prefix.primaryPosition"), "$prefix.primaryPosition",
                ),
                secondaryPositions = if (secondaryRaw.isEmpty()) {
                    emptySet()
                } else {
                    secondaryRaw.split(",")
                        .map { parseEnum<Position>(it, "$prefix.secondaryPositions") }
                        .toSet()
                },
                overall = parseInt(field("$prefix.overall"), "$prefix.overall"),
                potential = parseInt(field("$prefix.potential"), "$prefix.potential"),
                marketValueEur = parseLong(
                    field("$prefix.marketValueEur"), "$prefix.marketValueEur",
                ),
                weeklyWageEur = parseLong(
                    field("$prefix.weeklyWageEur"), "$prefix.weeklyWageEur",
                ),
                attributes = parseAttributes(
                    field("$prefix.attributes"), "$prefix.attributes",
                ),
            )
            player.id to player
        }
    }

    private fun readDevelopment(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): DevelopmentState {
        fun field(key: String): String = requiredField(fields, consumed, key)
        fun encodedSet(key: String): Set<String> {
            val raw = field(key)
            if (raw.isEmpty()) return emptySet()
            val values = raw.split(",").map { decodeText(it, key) }
            if (values.distinct().size != values.size) {
                fail(SaveError.Malformed("$key com valores duplicados"))
            }
            return values.toSet()
        }
        fun range(raw: String, key: String): EstimateRange {
            val parts = raw.split(",")
            if (parts.size != 2) fail(SaveError.Malformed("$key deve ter 2 números"))
            return EstimateRange(parseInt(parts[0], key), parseInt(parts[1], key))
        }

        val lastProcessed = parseLong(
            field("development.lastProcessedEpochDay"),
            "development.lastProcessedEpochDay",
        )
        val processedWeeks = encodedSet("development.processedTrainingWeeks")
        val processedIntakes = encodedSet("development.processedAcademyIntakes")
        fun minutesMap(key: String): Map<PlayerId, Int> {
            val raw = field(key)
            if (raw.isEmpty()) return emptyMap()
            val entries = raw.split(",").map { part ->
                val pair = part.split(":")
                if (pair.size != 2) fail(SaveError.Malformed("$key deve ter id:minutos"))
                PlayerId(parsePositiveLong(pair[0], key)) to parseInt(pair[1], key)
            }
            if (entries.map { it.first }.distinct().size != entries.size) {
                fail(SaveError.Malformed("$key com jogador duplicado"))
            }
            return entries.toMap()
        }
        val currentWeekStart = parseLong(
            field("development.currentWeekStartEpochDay"),
            "development.currentWeekStartEpochDay",
        )
        val currentWeekMinutes = minutesMap("development.currentWeekMinutes")
        val recentWeekCount = parseCount(
            field("development.recentWeekMinutes.count"),
            "development.recentWeekMinutes.count",
        )
        val recentWeekMinutes = (0 until recentWeekCount).map { index ->
            minutesMap("development.recentWeekMinutes.$index")
        }

        val planCount = parseCount(
            field("development.trainingPlan.count"), "development.trainingPlan.count",
        )
        val plans = (0 until planCount).map { index ->
            val prefix = "development.trainingPlan.$index"
            val individualCount = parseCount(
                field("$prefix.individual.count"), "$prefix.individual.count",
            )
            WeeklyTrainingPlan(
                clubId = ClubId(
                    parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId"),
                ),
                weekStartEpochDay = parseLong(
                    field("$prefix.weekStartEpochDay"), "$prefix.weekStartEpochDay",
                ),
                collectiveFocus = parseEnum<TrainingFocus>(
                    field("$prefix.collectiveFocus"), "$prefix.collectiveFocus",
                ),
                intensity = parseEnum<TrainingIntensity>(
                    field("$prefix.intensity"), "$prefix.intensity",
                ),
                presetId = decodeText(field("$prefix.presetId"), "$prefix.presetId"),
                individualFocuses = (0 until individualCount).map { focusIndex ->
                    val key = "$prefix.individual.$focusIndex"
                    val parts = field(key).split(",")
                    if (parts.size != 3) fail(SaveError.Malformed("$key deve ter 3 campos"))
                    IndividualTrainingFocus(
                        playerId = PlayerId(parsePositiveLong(parts[0], key)),
                        focus = parseEnum<TrainingFocus>(parts[1], key),
                        intensityOffset = parseInt(parts[2], key),
                    )
                },
                preparedByAssistant = parseBool(
                    field("$prefix.preparedByAssistant"), "$prefix.preparedByAssistant",
                ),
            )
        }

        val reportCount = parseCount(
            field("development.trainingReport.count"), "development.trainingReport.count",
        )
        val reports = (0 until reportCount).map { index ->
            val prefix = "development.trainingReport.$index"
            val entryCount = parseCount(field("$prefix.entry.count"), "$prefix.entry.count")
            WeeklyTrainingReport(
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                weekStartEpochDay = parseLong(
                    field("$prefix.weekStartEpochDay"), "$prefix.weekStartEpochDay",
                ),
                summary = decodeText(field("$prefix.summary"), "$prefix.summary"),
                entries = (0 until entryCount).map { entryIndex ->
                    val key = "$prefix.entry.$entryIndex"
                    val parts = field(key).split(",")
                    if (parts.size != 8) fail(SaveError.Malformed("$key deve ter 8 campos"))
                    TrainingReportEntry(
                        playerId = PlayerId(parsePositiveLong(parts[0], key)),
                        overallBefore = parseInt(parts[1], key),
                        overallAfter = parseInt(parts[2], key),
                        fatigueBefore = parseInt(parts[3], key),
                        fatigueAfter = parseInt(parts[4], key),
                        loadPoints = parseInt(parts[5], key),
                        flags = if (parts[6].isEmpty()) {
                            emptySet()
                        } else {
                            parts[6].split("+")
                                .map { parseEnum<TrainingReportFlag>(it, key) }
                                .toSet()
                        },
                        reason = decodeText(parts[7], key),
                    )
                },
            )
        }

        val clubCount = parseCount(field("development.club.count"), "development.club.count")
        val clubs = (0 until clubCount).map { index ->
            val key = "development.club.$index"
            val parts = field(key).split(",")
            if (parts.size != 8) fail(SaveError.Malformed("$key deve ter 8 números"))
            ClubDevelopmentState(
                clubId = ClubId(parsePositiveLong(parts[0], key)),
                academyLevel = parseInt(parts[1], key),
                trainingFacilitiesLevel = parseInt(parts[2], key),
                assistantQuality = parseInt(parts[3], key),
                youthCoachQuality = parseInt(parts[4], key),
                fitnessCoachQuality = parseInt(parts[5], key),
                academyInvestmentWeeklyEur = parseLong(parts[6], key),
                lastAcademyIntakeSeasonYear = parseInt(parts[7], key),
            )
        }

        val nextGeneratedSequence = parseLong(
            field("development.academy.nextGeneratedSequence"),
            "development.academy.nextGeneratedSequence",
        )
        val youthCount = parseCount(
            field("development.academy.youth.count"), "development.academy.youth.count",
        )
        val youth = (0 until youthCount).map { index ->
            val key = "development.academy.youth.$index"
            val parts = field(key).split(",")
            if (parts.size != 11) fail(SaveError.Malformed("$key deve ter 11 campos"))
            YouthPlayerState(
                playerId = PlayerId(parsePositiveLong(parts[0], key)),
                academyClubId = ClubId(parsePositiveLong(parts[1], key)),
                intakeSeasonYear = parseInt(parts[2], key),
                origin = parseEnum<YouthOrigin>(parts[3], key),
                status = parseEnum<YouthStatus>(parts[4], key),
                estimatedPotentialLow = parseInt(parts[5], key),
                estimatedPotentialHigh = parseInt(parts[6], key),
                careerExpectation = parseInt(parts[7], key),
                professionalMinutes = parseInt(parts[8], key),
                developmentScoreMilli = parseInt(parts[9], key),
                promotedEpochDay = parseLong(parts[10], key),
            )
        }
        val intakeCount = parseCount(
            field("development.academy.intake.count"), "development.academy.intake.count",
        )
        val intakes = (0 until intakeCount).map { index ->
            val prefix = "development.academy.intake.$index"
            val counts = field("$prefix.counts").split(",")
            if (counts.size != 3) fail(SaveError.Malformed("$prefix.counts deve ter 3 números"))
            val playerIdsRaw = field("$prefix.playerIds")
            AcademyIntakeRecord(
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                seasonYear = parseInt(field("$prefix.seasonYear"), "$prefix.seasonYear"),
                playerIds = if (playerIdsRaw.isEmpty()) {
                    emptyList()
                } else {
                    playerIdsRaw.split(",")
                        .map { PlayerId(parsePositiveLong(it, "$prefix.playerIds")) }
                },
                generatedCount = parseInt(counts[0], "$prefix.counts"),
                promotedCount = parseInt(counts[1], "$prefix.counts"),
                releasedCount = parseInt(counts[2], "$prefix.counts"),
            )
        }

        val nextScoutSequence = parseLong(
            field("development.scouting.nextScoutSequence"),
            "development.scouting.nextScoutSequence",
        )
        val nextMissionSequence = parseLong(
            field("development.scouting.nextMissionSequence"),
            "development.scouting.nextMissionSequence",
        )
        val nextReportSequence = parseLong(
            field("development.scouting.nextReportSequence"),
            "development.scouting.nextReportSequence",
        )
        val scoutCount = parseCount(
            field("development.scouting.scout.count"), "development.scouting.scout.count",
        )
        val scouts = (0 until scoutCount).map { index ->
            val prefix = "development.scouting.scout.$index"
            ScoutState(
                scoutId = decodeText(field("$prefix.scoutId"), "$prefix.scoutId"),
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                name = decodeText(field("$prefix.name"), "$prefix.name"),
                level = parseInt(field("$prefix.level"), "$prefix.level"),
                specialty = parseEnum<ScoutSpecialty>(
                    field("$prefix.specialty"), "$prefix.specialty",
                ),
                regionCode = decodeText(field("$prefix.regionCode"), "$prefix.regionCode"),
                weeklyWageEur = parseLong(
                    field("$prefix.weeklyWageEur"), "$prefix.weeklyWageEur",
                ),
                contractUntilSeasonYear = parseInt(
                    field("$prefix.contractUntilSeasonYear"),
                    "$prefix.contractUntilSeasonYear",
                ),
            )
        }
        val missionCount = parseCount(
            field("development.scouting.mission.count"),
            "development.scouting.mission.count",
        )
        val missions = (0 until missionCount).map { index ->
            val prefix = "development.scouting.mission.$index"
            val positionRaw = field("$prefix.position")
            val targetsRaw = field("$prefix.targetPlayerIds")
            ScoutMissionState(
                missionId = decodeText(field("$prefix.missionId"), "$prefix.missionId"),
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                scoutId = decodeText(field("$prefix.scoutId"), "$prefix.scoutId"),
                regionCode = decodeText(field("$prefix.regionCode"), "$prefix.regionCode"),
                position = if (positionRaw == "-") {
                    null
                } else {
                    parseEnum<Position>(positionRaw, "$prefix.position")
                },
                specialty = parseEnum<ScoutSpecialty>(
                    field("$prefix.specialty"), "$prefix.specialty",
                ),
                startedEpochDay = parseLong(
                    field("$prefix.startedEpochDay"), "$prefix.startedEpochDay",
                ),
                endsEpochDay = parseLong(field("$prefix.endsEpochDay"), "$prefix.endsEpochDay"),
                targetPlayerIds = if (targetsRaw.isEmpty()) {
                    emptyList()
                } else {
                    targetsRaw.split(",")
                        .map { PlayerId(parsePositiveLong(it, "$prefix.targetPlayerIds")) }
                },
                completed = parseBool(field("$prefix.completed"), "$prefix.completed"),
            )
        }
        val knowledgeCount = parseCount(
            field("development.scouting.knowledge.count"),
            "development.scouting.knowledge.count",
        )
        val knowledge = (0 until knowledgeCount).map { index ->
            val prefix = "development.scouting.knowledge.$index"
            val presetFit = parseInt(field("$prefix.presetFit"), "$prefix.presetFit")
            PlayerKnowledgeState(
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                playerId = PlayerId(
                    parsePositiveLong(field("$prefix.playerId"), "$prefix.playerId"),
                ),
                knowledgeMilli = parseInt(
                    field("$prefix.knowledgeMilli"), "$prefix.knowledgeMilli",
                ),
                observations = parseInt(field("$prefix.observations"), "$prefix.observations"),
                lastObservedEpochDay = parseLong(
                    field("$prefix.lastObservedEpochDay"), "$prefix.lastObservedEpochDay",
                ),
                estimatedPotential = range(
                    field("$prefix.estimatedPotential"), "$prefix.estimatedPotential",
                ),
                estimatedAttributes = parseEstimateMap(
                    field("$prefix.estimatedAttributes"), "$prefix.estimatedAttributes",
                ),
                confidence = parseInt(field("$prefix.confidence"), "$prefix.confidence"),
                presetFit = if (presetFit == -1) null else presetFit,
            )
        }
        val scoutReportCount = parseCount(
            field("development.scouting.report.count"), "development.scouting.report.count",
        )
        val scoutReports = (0 until scoutReportCount).map { index ->
            val prefix = "development.scouting.report.$index"
            ScoutReportState(
                reportId = decodeText(field("$prefix.reportId"), "$prefix.reportId"),
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                playerId = PlayerId(
                    parsePositiveLong(field("$prefix.playerId"), "$prefix.playerId"),
                ),
                scoutId = decodeText(field("$prefix.scoutId"), "$prefix.scoutId"),
                createdEpochDay = parseLong(
                    field("$prefix.createdEpochDay"), "$prefix.createdEpochDay",
                ),
                overall = parseInt(field("$prefix.overall"), "$prefix.overall"),
                estimatedPotential = range(
                    field("$prefix.estimatedPotential"), "$prefix.estimatedPotential",
                ),
                estimatedAttributes = parseEstimateMap(
                    field("$prefix.estimatedAttributes"), "$prefix.estimatedAttributes",
                ),
                confidence = parseInt(field("$prefix.confidence"), "$prefix.confidence"),
                presetFit = parseInt(field("$prefix.presetFit"), "$prefix.presetFit"),
                recommendation = parseEnum<ScoutRecommendation>(
                    field("$prefix.recommendation"), "$prefix.recommendation",
                ),
                summary = decodeText(field("$prefix.summary"), "$prefix.summary"),
            )
        }
        val shortlistCount = parseCount(
            field("development.scouting.shortlist.count"),
            "development.scouting.shortlist.count",
        )
        val shortlist = (0 until shortlistCount).map { index ->
            val prefix = "development.scouting.shortlist.$index"
            ShortlistEntryState(
                clubId = ClubId(parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId")),
                playerId = PlayerId(
                    parsePositiveLong(field("$prefix.playerId"), "$prefix.playerId"),
                ),
                addedEpochDay = parseLong(
                    field("$prefix.addedEpochDay"), "$prefix.addedEpochDay",
                ),
                priority = parseInt(field("$prefix.priority"), "$prefix.priority"),
                note = decodeText(field("$prefix.note"), "$prefix.note"),
            )
        }

        return DevelopmentState(
            trainingPlans = plans.associateBy { it.clubId },
            trainingReports = reports,
            clubs = clubs.associateBy { it.clubId },
            academy = AcademyState(
                youth = youth.associateBy { it.playerId },
                intakes = intakes,
                nextGeneratedSequence = nextGeneratedSequence,
            ),
            scouting = ScoutingState(
                scouts = scouts.associateBy { it.scoutId },
                missions = missions.associateBy { it.missionId },
                knowledge = knowledge.associateBy { it.key },
                reports = scoutReports,
                shortlist = shortlist.associateBy { it.key },
                nextScoutSequence = nextScoutSequence,
                nextMissionSequence = nextMissionSequence,
                nextReportSequence = nextReportSequence,
            ),
            processedTrainingWeeks = processedWeeks,
            processedAcademyIntakes = processedIntakes,
            lastProcessedEpochDay = lastProcessed,
            currentWeekStartEpochDay = currentWeekStart,
            currentWeekMinutes = currentWeekMinutes,
            recentWeekMinutes = recentWeekMinutes,
        )
    }

    /**
     * Gestão v5 inteira. Seção ausente/truncada é [SaveError.MissingField]
     * (via [requiredField]), enum desconhecido é [SaveError.Malformed]
     * (via [parseEnum]) e valor fora da faixa cai no invariante do data
     * class, convertido em erro tipado por [decode] — nunca estado
     * fabricado. Chaves duplicadas em listas indexadas (diretoria,
     * funcionário, memória, reputação, conjuntos de chaves) são erro:
     * montar mapa/conjunto em silêncio esconderia a duplicidade.
     */
    private fun readManagement(
        fields: Map<String, String>,
        consumed: MutableSet<String>,
    ): ManagementState {
        fun field(key: String): String = requiredField(fields, consumed, key)

        fun keyList(countKey: String, itemPrefix: String): List<String> {
            val count = parseCount(field(countKey), countKey)
            val values = (0 until count).map { index ->
                val key = "$itemPrefix.$index"
                decodeText(field(key), key)
            }
            if (values.distinct().size != values.size) {
                fail(SaveError.Malformed("$itemPrefix com chave duplicada"))
            }
            return values
        }

        fun <T> distinctOrFail(values: List<T>, fieldName: String): List<T> {
            if (values.distinct().size != values.size) {
                fail(SaveError.Malformed("$fieldName com chave duplicada"))
            }
            return values
        }

        val lastProcessedEpochDay = parseLong(
            field("management.lastProcessedEpochDay"),
            "management.lastProcessedEpochDay",
        )
        val processedEffectKeys = keyList(
            "management.processedEffectKey.count",
            "management.processedEffectKey",
        ).toSet()

        val reputationCount = parseCount(
            field("management.dynamicReputation.count"),
            "management.dynamicReputation.count",
        )
        val reputationEntries = (0 until reputationCount).map { index ->
            val key = "management.dynamicReputation.$index"
            val parts = field(key).split(",")
            if (parts.size != 2) {
                fail(SaveError.Malformed("$key deve ter 2 campos"))
            }
            ClubId(parsePositiveLong(parts[0], key)) to parseInt(parts[1], key)
        }
        distinctOrFail(
            reputationEntries.map { it.first },
            "management.dynamicReputation",
        )
        val dynamicReputation = reputationEntries.toMap()

        val boardCount = parseCount(
            field("management.board.count"), "management.board.count",
        )
        val boardList = (0 until boardCount).map { index ->
            val prefix = "management.board.$index"
            val objectiveCount = parseCount(
                field("$prefix.objective.count"), "$prefix.objective.count",
            )
            val objectives = (0 until objectiveCount).map { objectiveIndex ->
                val objectivePrefix = "$prefix.objective.$objectiveIndex"
                val consequenceKey = "$objectivePrefix.consequence"
                val consequenceParts = field(consequenceKey).split(",")
                if (consequenceParts.size != 9) {
                    fail(
                        SaveError.Malformed(
                            "$consequenceKey deve ter 9 números",
                        ),
                    )
                }
                BoardObjective(
                    id = decodeText(
                        field("$objectivePrefix.id"), "$objectivePrefix.id",
                    ),
                    kind = parseEnum<BoardObjectiveKind>(
                        field("$objectivePrefix.kind"), "$objectivePrefix.kind",
                    ),
                    metric = parseEnum<BoardObjectiveMetric>(
                        field("$objectivePrefix.metric"),
                        "$objectivePrefix.metric",
                    ),
                    competitionId = parseNullableCompetitionId(
                        field("$objectivePrefix.competitionId"),
                        "$objectivePrefix.competitionId",
                    ),
                    title = decodeText(
                        field("$objectivePrefix.title"), "$objectivePrefix.title",
                    ),
                    description = decodeText(
                        field("$objectivePrefix.description"),
                        "$objectivePrefix.description",
                    ),
                    targetValue = parseLong(
                        field("$objectivePrefix.targetValue"),
                        "$objectivePrefix.targetValue",
                    ),
                    stretchValue = parseLong(
                        field("$objectivePrefix.stretchValue"),
                        "$objectivePrefix.stretchValue",
                    ),
                    weight = parseInt(
                        field("$objectivePrefix.weight"), "$objectivePrefix.weight",
                    ),
                    seasonYear = parseInt(
                        field("$objectivePrefix.seasonYear"),
                        "$objectivePrefix.seasonYear",
                    ),
                    createdEpochDay = parseLong(
                        field("$objectivePrefix.createdEpochDay"),
                        "$objectivePrefix.createdEpochDay",
                    ),
                    deadlineEpochDay = parseLong(
                        field("$objectivePrefix.deadlineEpochDay"),
                        "$objectivePrefix.deadlineEpochDay",
                    ),
                    status = parseEnum<BoardObjectiveStatus>(
                        field("$objectivePrefix.status"),
                        "$objectivePrefix.status",
                    ),
                    consequence = BoardObjectiveConsequence(
                        budgetDeltaEurOnMet = parseLong(
                            consequenceParts[0], consequenceKey,
                        ),
                        budgetDeltaEurOnExceeded = parseLong(
                            consequenceParts[1], consequenceKey,
                        ),
                        budgetDeltaEurOnFailed = parseLong(
                            consequenceParts[2], consequenceKey,
                        ),
                        patienceDeltaOnMet = parseInt(
                            consequenceParts[3], consequenceKey,
                        ),
                        patienceDeltaOnExceeded = parseInt(
                            consequenceParts[4], consequenceKey,
                        ),
                        patienceDeltaOnFailed = parseInt(
                            consequenceParts[5], consequenceKey,
                        ),
                        reputationDeltaOnMet = parseInt(
                            consequenceParts[6], consequenceKey,
                        ),
                        reputationDeltaOnExceeded = parseInt(
                            consequenceParts[7], consequenceKey,
                        ),
                        reputationDeltaOnFailed = parseInt(
                            consequenceParts[8], consequenceKey,
                        ),
                    ),
                    finalValue = parseNullableLong(
                        field("$objectivePrefix.finalValue"),
                        "$objectivePrefix.finalValue",
                    ),
                    resolvedEpochDay = parseNullableLong(
                        field("$objectivePrefix.resolvedEpochDay"),
                        "$objectivePrefix.resolvedEpochDay",
                    ),
                )
            }
            val historyCount = parseCount(
                field("$prefix.confidenceHistory.count"),
                "$prefix.confidenceHistory.count",
            )
            val confidenceHistory = (0 until historyCount).map { eventIndex ->
                val key = "$prefix.confidenceHistory.$eventIndex"
                val parts = field(key).split(",")
                if (parts.size != 9) {
                    fail(SaveError.Malformed("$key deve ter 9 campos"))
                }
                BoardConfidenceEvent(
                    key = decodeText(parts[0], key),
                    sourceKey = decodeText(parts[1], key),
                    epochDay = parseLong(parts[2], key),
                    cause = parseEnum<BoardConfidenceCause>(parts[3], key),
                    description = decodeText(parts[4], key),
                    confidenceBefore = parseInt(parts[5], key),
                    confidenceAfter = parseInt(parts[6], key),
                    patienceDelta = parseInt(parts[7], key),
                    fanSupportDelta = parseInt(parts[8], key),
                )
            }
            val answerCount = parseCount(
                field("$prefix.interview.answer.count"),
                "$prefix.interview.answer.count",
            )
            val answers = (0 until answerCount).map { answerIndex ->
                val key = "$prefix.interview.answer.$answerIndex"
                val parts = field(key).split(",")
                if (parts.size != 2) {
                    fail(SaveError.Malformed("$key deve ter 2 campos"))
                }
                BoardInterviewAnswer(
                    questionId = decodeText(parts[0], key),
                    optionId = decodeText(parts[1], key),
                )
            }
            val lastFinancialHealthRaw = field("$prefix.lastFinancialHealth")
            BoardState(
                clubId = ClubId(
                    parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId"),
                ),
                confidence = parseInt(
                    field("$prefix.confidence"), "$prefix.confidence",
                ),
                patience = parseInt(field("$prefix.patience"), "$prefix.patience"),
                ambition = parseInt(field("$prefix.ambition"), "$prefix.ambition"),
                fanSupport = parseInt(
                    field("$prefix.fanSupport"), "$prefix.fanSupport",
                ),
                seasonYear = parseInt(
                    field("$prefix.seasonYear"), "$prefix.seasonYear",
                ),
                objectives = objectives,
                confidenceHistory = confidenceHistory,
                interview = BoardInterviewState(
                    status = parseEnum<BoardInterviewStatus>(
                        field("$prefix.interview.status"),
                        "$prefix.interview.status",
                    ),
                    context = parseEnum<BoardInterviewContext>(
                        field("$prefix.interview.context"),
                        "$prefix.interview.context",
                    ),
                    answers = answers,
                    completedEpochDay = parseNullableLong(
                        field("$prefix.interview.completedEpochDay"),
                        "$prefix.interview.completedEpochDay",
                    ),
                    stateCompetitionId = parseNullableCompetitionId(
                        field("$prefix.interview.stateCompetitionId"),
                        "$prefix.interview.stateCompetitionId",
                    ),
                ),
                pressure = BoardPressureState(
                    level = parseEnum<BoardPressureLevel>(
                        field("$prefix.pressure.level"), "$prefix.pressure.level",
                    ),
                    sinceEpochDay = parseLong(
                        field("$prefix.pressure.sinceEpochDay"),
                        "$prefix.pressure.sinceEpochDay",
                    ),
                    ultimatumDeadlineEpochDay = parseNullableLong(
                        field("$prefix.pressure.ultimatumDeadlineEpochDay"),
                        "$prefix.pressure.ultimatumDeadlineEpochDay",
                    ),
                    ultimatumMinConfidence = parseNullableInt(
                        field("$prefix.pressure.ultimatumMinConfidence"),
                        "$prefix.pressure.ultimatumMinConfidence",
                    ),
                    budgetRestrictionPercent = parseInt(
                        field("$prefix.pressure.budgetRestrictionPercent"),
                        "$prefix.pressure.budgetRestrictionPercent",
                    ),
                    reason = decodeText(
                        field("$prefix.pressure.reason"), "$prefix.pressure.reason",
                    ),
                ),
                processedEvaluationKeys = keyList(
                    "$prefix.processedEvaluationKey.count",
                    "$prefix.processedEvaluationKey",
                ),
                lastEvaluationEpochDay = parseLong(
                    field("$prefix.lastEvaluationEpochDay"),
                    "$prefix.lastEvaluationEpochDay",
                ),
                lastFinancialHealth = if (lastFinancialHealthRaw == "-") {
                    null
                } else {
                    parseEnum<FinancialHealth>(
                        lastFinancialHealthRaw, "$prefix.lastFinancialHealth",
                    )
                },
            )
        }
        distinctOrFail(boardList.map { it.clubId }, "management.board")
        val boards = boardList.associateBy { it.clubId }

        val nextStaffSequence = parseLong(
            field("management.staff.nextStaffSequence"),
            "management.staff.nextStaffSequence",
        )
        val nextEffectSequence = parseLong(
            field("management.staff.nextEffectSequence"),
            "management.staff.nextEffectSequence",
        )
        val memberCount = parseCount(
            field("management.staff.member.count"),
            "management.staff.member.count",
        )
        val memberList = (0 until memberCount).map { index ->
            val prefix = "management.staff.member.$index"
            StaffMember(
                id = decodeText(field("$prefix.id"), "$prefix.id"),
                clubId = ClubId(
                    parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId"),
                ),
                role = parseEnum<StaffRole>(field("$prefix.role"), "$prefix.role"),
                name = decodeText(field("$prefix.name"), "$prefix.name"),
                quality = parseInt(field("$prefix.quality"), "$prefix.quality"),
                specialty = parseEnum<StaffSpecialty>(
                    field("$prefix.specialty"), "$prefix.specialty",
                ),
                weeklyWageEur = parseLong(
                    field("$prefix.weeklyWageEur"), "$prefix.weeklyWageEur",
                ),
                contractStartSeasonYear = parseInt(
                    field("$prefix.contractStartSeasonYear"),
                    "$prefix.contractStartSeasonYear",
                ),
                contractUntilSeasonYear = parseInt(
                    field("$prefix.contractUntilSeasonYear"),
                    "$prefix.contractUntilSeasonYear",
                ),
                hiredEpochDay = parseLong(
                    field("$prefix.hiredEpochDay"), "$prefix.hiredEpochDay",
                ),
                scoutLevel = parseNullableInt(
                    field("$prefix.scoutLevel"), "$prefix.scoutLevel",
                ),
                regionCode = parseNullableText(
                    field("$prefix.regionCode"), "$prefix.regionCode",
                ),
            )
        }
        distinctOrFail(memberList.map { it.id }, "management.staff.member")
        val clubMemoryCount = parseCount(
            field("management.staff.clubMemory.count"),
            "management.staff.clubMemory.count",
        )
        val clubMemoryList = (0 until clubMemoryCount).map { index ->
            val prefix = "management.staff.clubMemory.$index"
            val roleCount = parseCount(
                field("$prefix.lastChangeByRole.count"),
                "$prefix.lastChangeByRole.count",
            )
            val roleEntries = (0 until roleCount).map { roleIndex ->
                val key = "$prefix.lastChangeByRole.$roleIndex"
                val parts = field(key).split(",")
                if (parts.size != 2) {
                    fail(SaveError.Malformed("$key deve ter 2 campos"))
                }
                parseEnum<StaffRole>(parts[0], key) to parseLong(parts[1], key)
            }
            distinctOrFail(
                roleEntries.map { it.first },
                "$prefix.lastChangeByRole",
            )
            StaffClubMemory(
                clubId = ClubId(
                    parsePositiveLong(field("$prefix.clubId"), "$prefix.clubId"),
                ),
                lastCpuReviewEpochDay = parseLong(
                    field("$prefix.lastCpuReviewEpochDay"),
                    "$prefix.lastCpuReviewEpochDay",
                ),
                lastCpuChangeEpochDay = parseLong(
                    field("$prefix.lastCpuChangeEpochDay"),
                    "$prefix.lastCpuChangeEpochDay",
                ),
                cpuChangesSeasonYear = parseInt(
                    field("$prefix.cpuChangesSeasonYear"),
                    "$prefix.cpuChangesSeasonYear",
                ),
                cpuChangesInSeason = parseInt(
                    field("$prefix.cpuChangesInSeason"),
                    "$prefix.cpuChangesInSeason",
                ),
                lastChangeEpochDayByRole = roleEntries.toMap(),
            )
        }
        distinctOrFail(
            clubMemoryList.map { it.clubId },
            "management.staff.clubMemory",
        )
        val staff = StaffState(
            members = memberList.associateBy { it.id },
            nextStaffSequence = nextStaffSequence,
            nextEffectSequence = nextEffectSequence,
            clubMemory = clubMemoryList.associateBy { it.clubId },
        )
        val messageCount = parseCount(
            field("management.inbox.message.count"),
            "management.inbox.message.count",
        )
        val messages = (0 until messageCount).map { index ->
            val prefix = "management.inbox.message.$index"
            val decisionPresent = parseBool(
                field("$prefix.decision.present"), "$prefix.decision.present",
            )
            val decision = if (!decisionPresent) {
                null
            } else {
                val optionCount = parseCount(
                    field("$prefix.decision.option.count"),
                    "$prefix.decision.option.count",
                )
                val options = (0 until optionCount).map { optionIndex ->
                    val optionPrefix = "$prefix.decision.option.$optionIndex"
                    val effectCount = parseCount(
                        field("$optionPrefix.effect.count"),
                        "$optionPrefix.effect.count",
                    )
                    MessageDecisionOption(
                        id = decodeText(
                            field("$optionPrefix.id"), "$optionPrefix.id",
                        ),
                        label = decodeText(
                            field("$optionPrefix.label"), "$optionPrefix.label",
                        ),
                        effects = (0 until effectCount).map { effectIndex ->
                            val key = "$optionPrefix.effect.$effectIndex"
                            parseMessageEffect(field(key), key)
                        },
                    )
                }
                val ignoredCount = parseCount(
                    field("$prefix.decision.ignoredEffect.count"),
                    "$prefix.decision.ignoredEffect.count",
                )
                MessageDecision(
                    kind = parseEnum<MessageDecisionKind>(
                        field("$prefix.decision.kind"), "$prefix.decision.kind",
                    ),
                    options = options,
                    expiresEpochDay = parseLong(
                        field("$prefix.decision.expiresEpochDay"),
                        "$prefix.decision.expiresEpochDay",
                    ),
                    ignoredEffects = (0 until ignoredCount).map { effectIndex ->
                        val key = "$prefix.decision.ignoredEffect.$effectIndex"
                        parseMessageEffect(field(key), key)
                    },
                    status = parseEnum<MessageDecisionStatus>(
                        field("$prefix.decision.status"),
                        "$prefix.decision.status",
                    ),
                    chosenOptionId = parseNullableText(
                        field("$prefix.decision.chosenOptionId"),
                        "$prefix.decision.chosenOptionId",
                    ),
                    resolvedEpochDay = parseNullableLong(
                        field("$prefix.decision.resolvedEpochDay"),
                        "$prefix.decision.resolvedEpochDay",
                    ),
                )
            }
            InboxMessage(
                sourceKey = decodeText(
                    field("$prefix.sourceKey"), "$prefix.sourceKey",
                ),
                sourceKind = parseEnum<MessageSourceKind>(
                    field("$prefix.sourceKind"), "$prefix.sourceKind",
                ),
                title = decodeText(field("$prefix.title"), "$prefix.title"),
                body = decodeText(field("$prefix.body"), "$prefix.body"),
                createdEpochDay = parseLong(
                    field("$prefix.createdEpochDay"), "$prefix.createdEpochDay",
                ),
                expiresEpochDay = parseLong(
                    field("$prefix.expiresEpochDay"), "$prefix.expiresEpochDay",
                ),
                priority = parseEnum<MessagePriority>(
                    field("$prefix.priority"), "$prefix.priority",
                ),
                read = parseBool(field("$prefix.read"), "$prefix.read"),
                clubId = parseNullableClubId(
                    field("$prefix.clubId"), "$prefix.clubId",
                ),
                playerId = parseNullablePlayerId(
                    field("$prefix.playerId"), "$prefix.playerId",
                ),
                competitionId = parseNullableCompetitionId(
                    field("$prefix.competitionId"), "$prefix.competitionId",
                ),
                amountEur = parseLong(
                    field("$prefix.amountEur"), "$prefix.amountEur",
                ),
                decision = decision,
            )
        }
        val inbox = InboxState(
            messages = messages,
            processedSourceKeys = keyList(
                "management.inbox.processedSourceKey.count",
                "management.inbox.processedSourceKey",
            ).toSet(),
        )
        val historyPresent = parseBool(
            field("management.managerHistory.present"),
            "management.managerHistory.present",
        )
        val managerHistory = if (!historyPresent) {
            null
        } else {
            val prefix = "management.managerHistory"
            val tenureCount = parseCount(
                field("$prefix.tenure.count"), "$prefix.tenure.count",
            )
            val tenures = (0 until tenureCount).map { index ->
                val key = "$prefix.tenure.$index"
                val parts = field(key).split(",")
                if (parts.size != 5) {
                    fail(SaveError.Malformed("$key deve ter 5 campos"))
                }
                ClubTenure(
                    clubId = ClubId(parsePositiveLong(parts[0], key)),
                    clubName = decodeText(parts[1], key),
                    startedEpochDay = parseLong(parts[2], key),
                    endedEpochDay = parseNullableLong(parts[3], key),
                    endReason = parseEnum<TenureEndReason>(parts[4], key),
                )
            }
            val seasonCount = parseCount(
                field("$prefix.season.count"), "$prefix.season.count",
            )
            val seasons = (0 until seasonCount).map { index ->
                val seasonPrefix = "$prefix.season.$index"
                val recordKey = "$seasonPrefix.record"
                val recordParts = field(recordKey).split(",")
                if (recordParts.size != 6) {
                    fail(SaveError.Malformed("$recordKey deve ter 6 números"))
                }
                val recordValues = recordParts.map { parseInt(it, recordKey) }
                ManagerSeasonRecord(
                    key = decodeText(
                        field("$seasonPrefix.key"), "$seasonPrefix.key",
                    ),
                    seasonYear = parseInt(
                        field("$seasonPrefix.seasonYear"),
                        "$seasonPrefix.seasonYear",
                    ),
                    clubId = ClubId(
                        parsePositiveLong(
                            field("$seasonPrefix.clubId"), "$seasonPrefix.clubId",
                        ),
                    ),
                    clubName = decodeText(
                        field("$seasonPrefix.clubName"), "$seasonPrefix.clubName",
                    ),
                    competitionId = parseNullableCompetitionId(
                        field("$seasonPrefix.competitionId"),
                        "$seasonPrefix.competitionId",
                    ),
                    competitionName = decodeText(
                        field("$seasonPrefix.competitionName"),
                        "$seasonPrefix.competitionName",
                    ),
                    finalPosition = parseNullableInt(
                        field("$seasonPrefix.finalPosition"),
                        "$seasonPrefix.finalPosition",
                    ),
                    clubCount = parseNullableInt(
                        field("$seasonPrefix.clubCount"),
                        "$seasonPrefix.clubCount",
                    ),
                    champion = parseBool(
                        field("$seasonPrefix.champion"), "$seasonPrefix.champion",
                    ),
                    playoffWinner = parseBool(
                        field("$seasonPrefix.playoffWinner"),
                        "$seasonPrefix.playoffWinner",
                    ),
                    promoted = parseBool(
                        field("$seasonPrefix.promoted"), "$seasonPrefix.promoted",
                    ),
                    relegated = parseBool(
                        field("$seasonPrefix.relegated"),
                        "$seasonPrefix.relegated",
                    ),
                    matches = recordValues[0],
                    wins = recordValues[1],
                    draws = recordValues[2],
                    losses = recordValues[3],
                    goalsFor = recordValues[4],
                    goalsAgainst = recordValues[5],
                )
            }
            val awardCount = parseCount(
                field("$prefix.award.count"), "$prefix.award.count",
            )
            val awards = (0 until awardCount).map { index ->
                val key = "$prefix.award.$index"
                val parts = field(key).split(",")
                if (parts.size != 5) {
                    fail(SaveError.Malformed("$key deve ter 5 campos"))
                }
                ManagerAward(
                    key = decodeText(parts[0], key),
                    seasonYear = parseInt(parts[1], key),
                    title = decodeText(parts[2], key),
                    epochDay = parseLong(parts[3], key),
                    clubId = parseNullableClubId(parts[4], key),
                )
            }
            val recordCount = parseCount(
                field("$prefix.record.count"), "$prefix.record.count",
            )
            val records = (0 until recordCount).map { index ->
                val key = "$prefix.record.$index"
                val parts = field(key).split(",")
                if (parts.size != 6) {
                    fail(SaveError.Malformed("$key deve ter 6 campos"))
                }
                ManagerRecordEntry(
                    key = decodeText(parts[0], key),
                    label = decodeText(parts[1], key),
                    value = parseLong(parts[2], key),
                    epochDay = parseLong(parts[3], key),
                    clubId = parseNullableClubId(parts[4], key),
                    detail = decodeText(parts[5], key),
                )
            }
            val totalsKey = "$prefix.totals"
            val totalsParts = field(totalsKey).split(",")
            if (totalsParts.size != 6) {
                fail(SaveError.Malformed("$totalsKey deve ter 6 números"))
            }
            val totals = totalsParts.map { parseInt(it, totalsKey) }
            ManagerCareerHistory(
                identity = ManagerIdentity(
                    managerId = decodeText(
                        field("$prefix.identity.managerId"),
                        "$prefix.identity.managerId",
                    ),
                    name = decodeText(
                        field("$prefix.identity.name"), "$prefix.identity.name",
                    ),
                    nationalityCode = decodeText(
                        field("$prefix.identity.nationalityCode"),
                        "$prefix.identity.nationalityCode",
                    ),
                    birthEpochDay = parseNullableLong(
                        field("$prefix.identity.birthEpochDay"),
                        "$prefix.identity.birthEpochDay",
                    ),
                ),
                reputation = parseInt(
                    field("$prefix.reputation"), "$prefix.reputation",
                ),
                tenures = tenures,
                seasons = seasons,
                awards = awards,
                records = records,
                processedMatchKeys = keyList(
                    "$prefix.processedMatchKey.count",
                    "$prefix.processedMatchKey",
                ).toSet(),
                countedSeasonKeys = keyList(
                    "$prefix.countedSeasonKey.count",
                    "$prefix.countedSeasonKey",
                ).toSet(),
                totalMatches = totals[0],
                totalWins = totals[1],
                totalDraws = totals[2],
                totalLosses = totals[3],
                totalGoalsFor = totals[4],
                totalGoalsAgainst = totals[5],
            )
        }

        val managerMarketPresent = parseBool(
            field("management.managerMarket.present"),
            "management.managerMarket.present",
        )
        val managerMarket = if (!managerMarketPresent) {
            null
        } else {
            val prefix = "management.managerMarket"
            val clubCount = parseCount(
                field("$prefix.club.count"), "$prefix.club.count",
            )
            val marketClubs = (0 until clubCount).map { index ->
                val key = "$prefix.club.$index"
                val parts = field(key).split(",")
                if (parts.size != 7) {
                    fail(SaveError.Malformed("$key deve ter 7 campos"))
                }
                ClubEmploymentState(
                    clubId = ClubId(parsePositiveLong(parts[0], key)),
                    clubName = decodeText(parts[1], key),
                    clubReputation = parseInt(parts[2], key),
                    leagueTier = parseInt(parts[3], key),
                    managerId = parseNullableText(parts[4], key),
                    vacancySinceEpochDay = parseNullableLong(parts[5], key),
                    lastManagerChangeEpochDay = parseNullableLong(parts[6], key),
                )
            }
            val cpuCount = parseCount(
                field("$prefix.cpuManager.count"), "$prefix.cpuManager.count",
            )
            val cpuManagers = (0 until cpuCount).map { index ->
                val key = "$prefix.cpuManager.$index"
                val parts = field(key).split(",")
                if (parts.size != 5) {
                    fail(SaveError.Malformed("$key deve ter 5 campos"))
                }
                CpuManager(
                    managerId = decodeText(parts[0], key),
                    name = decodeText(parts[1], key),
                    reputation = parseInt(parts[2], key),
                    currentClubId = parseNullableClubId(parts[3], key),
                    unemployedSinceEpochDay = parseNullableLong(parts[4], key),
                )
            }
            val offerCount = parseCount(
                field("$prefix.userOffer.count"), "$prefix.userOffer.count",
            )
            val userOffers = (0 until offerCount).map { index ->
                val offerPrefix = "$prefix.userOffer.$index"
                JobOffer(
                    id = decodeText(
                        field("$offerPrefix.id"), "$offerPrefix.id",
                    ),
                    clubId = ClubId(
                        parsePositiveLong(
                            field("$offerPrefix.clubId"), "$offerPrefix.clubId",
                        ),
                    ),
                    clubName = decodeText(
                        field("$offerPrefix.clubName"), "$offerPrefix.clubName",
                    ),
                    offeredEpochDay = parseLong(
                        field("$offerPrefix.offeredEpochDay"),
                        "$offerPrefix.offeredEpochDay",
                    ),
                    expiresEpochDay = parseLong(
                        field("$offerPrefix.expiresEpochDay"),
                        "$offerPrefix.expiresEpochDay",
                    ),
                    weeklySalaryEur = parseLong(
                        field("$offerPrefix.weeklySalaryEur"),
                        "$offerPrefix.weeklySalaryEur",
                    ),
                    contractYears = parseInt(
                        field("$offerPrefix.contractYears"),
                        "$offerPrefix.contractYears",
                    ),
                    objective = parseEnum<JobObjective>(
                        field("$offerPrefix.objective"), "$offerPrefix.objective",
                    ),
                    objectiveSummary = decodeText(
                        field("$offerPrefix.objectiveSummary"),
                        "$offerPrefix.objectiveSummary",
                    ),
                    clubReputation = parseInt(
                        field("$offerPrefix.clubReputation"),
                        "$offerPrefix.clubReputation",
                    ),
                    status = parseEnum<JobOfferStatus>(
                        field("$offerPrefix.status"), "$offerPrefix.status",
                    ),
                    decidedEpochDay = parseNullableLong(
                        field("$offerPrefix.decidedEpochDay"),
                        "$offerPrefix.decidedEpochDay",
                    ),
                )
            }
            ManagerMarketState(
                userManagerId = decodeText(
                    field("$prefix.userManagerId"), "$prefix.userManagerId",
                ),
                clubs = marketClubs,
                cpuManagers = cpuManagers,
                userOffers = userOffers,
                userClubId = parseNullableClubId(
                    field("$prefix.userClubId"), "$prefix.userClubId",
                ),
                userUnemployedSinceEpochDay = parseNullableLong(
                    field("$prefix.userUnemployedSinceEpochDay"),
                    "$prefix.userUnemployedSinceEpochDay",
                ),
                lastProcessedEpochDay = parseLong(
                    field("$prefix.lastProcessedEpochDay"),
                    "$prefix.lastProcessedEpochDay",
                ),
            )
        }

        // Consistência de chave entre as duas metades do treinador: o ID
        // do mercado é, por contrato do modelo, o da identidade.
        if (managerHistory != null && managerMarket != null &&
            managerHistory.identity.managerId != managerMarket.userManagerId
        ) {
            fail(
                SaveError.Malformed(
                    "management: userManagerId do mercado difere da " +
                        "identidade do histórico",
                ),
            )
        }

        return ManagementState(
            boards = boards,
            staff = staff,
            inbox = inbox,
            managerHistory = managerHistory,
            managerMarket = managerMarket,
            dynamicReputation = dynamicReputation,
            lastProcessedEpochDay = lastProcessedEpochDay,
            processedEffectKeys = processedEffectKeys,
        )
    }

    // ------------------------------------------------------------ atomic plan

    /**
     * Monta o plano de escrita atômica do slot (carreira apenas). A camada
     * de dados executa [AtomicWritePlan.steps] sobre os arquivos nomeados
     * no plano; em qualquer falha no meio, o save anterior (ou o backup)
     * continua válido.
     */
    fun planAtomicWrite(
        slotName: String,
        state: CareerState,
        contentVersion: Int = CURRENT_CONTENT_VERSION,
        engineVersion: Int = CURRENT_ENGINE_VERSION,
    ): AtomicWritePlan = planAtomicWrite(slotName, encode(state, contentVersion, engineVersion))

    /** Plano de escrita atômica do slot com o mundo completo. */
    fun planAtomicWrite(
        slotName: String,
        world: SeasonWorldState,
        contentVersion: Int = CURRENT_CONTENT_VERSION,
        engineVersion: Int = CURRENT_ENGINE_VERSION,
    ): AtomicWritePlan =
        planAtomicWrite(slotName, encodeWorld(world, contentVersion, engineVersion))

    private fun planAtomicWrite(slotName: String, content: String): AtomicWritePlan {
        require(slotName.matches(SLOT_NAME_REGEX)) {
            "planAtomicWrite: slotName inválido: '$slotName' (use letras, dígitos, '-' e '_')"
        }
        val payload = content.substringAfter("checksum=", "")
            .substringAfter("\n", "")
        return AtomicWritePlan(
            slotName = slotName,
            tempFileName = "$slotName.pmsave.tmp",
            finalFileName = "$slotName.pmsave",
            backupFileName = "$slotName.pmsave.bak",
            content = content,
            checksum = checksumHex(payload),
            steps = AtomicWriteStep.values().toList(),
        )
    }

    // ---------------------------------------------------------------- helpers

    /** Checksum FNV-1a 64 do payload, 16 dígitos hex minúsculos. */
    fun checksumHex(payload: String): String = checksumHex(payload as CharSequence)

    /** Checksum do payload a partir das linhas, sem remontar a string. */
    private fun checksumHexLines(lines: List<String>): String {
        var hash = DeterministicRng.fnv1a64("")
        for ((index, line) in lines.withIndex()) {
            if (index > 0) hash = DeterministicRng.fnv1a64Continue(hash, '\n')
            hash = DeterministicRng.fnv1a64Continue(hash, line)
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }

    private fun checksumHex(payload: CharSequence): String {
        val hash = DeterministicRng.fnv1a64(payload)
        return hash.toULong().toString(16).padStart(16, '0')
    }

    /** String -> hex dos bytes UTF-8 (sem separador/escape para dar errado). */
    internal fun encodeText(text: String): String = bytesToHex(text.encodeToByteArray())

    private fun decodeText(hex: String, field: String): String {
        if (hex.length % 2 != 0) fail(SaveError.Malformed("$field: hex com tamanho ímpar"))
        val bytes = ByteArray(hex.length / 2)
        var i = 0
        while (i < hex.length) {
            // Mesmo aceite do toIntOrNull(16) por par, inclusive sinal
            // ("+a"/"-1"), sem substring por byte.
            val low = hexValue(hex[i + 1])
            val value = when (hex[i]) {
                '+' -> low
                '-' -> -low
                else -> {
                    val high = hexValue(hex[i])
                    if (high < 0) -1 else high * 16 + low
                }
            }
            if (low < 0 || value < -128 || (hex[i] != '-' && value < 0)) {
                fail(SaveError.Malformed("$field: hex inválido"))
            }
            bytes[i / 2] = value.toByte()
            i += 2
        }
        return bytes.decodeToString()
    }

    private fun headerInt(header: Map<String, String>, key: String): Int {
        val raw = header[key] ?: fail(SaveError.MissingField(key))
        return parseInt(raw, key)
    }

    private inline fun parseInt(raw: String, field: String): Int =
        raw.toIntOrNull() ?: fail(SaveError.Malformed("$field: inteiro ilegível: '$raw'"))

    private inline fun parseLong(raw: String, field: String): Long =
        raw.toLongOrNull() ?: fail(SaveError.Malformed("$field: long ilegível: '$raw'"))

    private fun parsePositiveLong(raw: String, field: String): Long {
        val value = parseLong(raw, field)
        if (value <= 0L) fail(SaveError.OutOfBounds(field, raw))
        return value
    }

    private fun parseCount(raw: String, field: String): Int {
        val value = parseInt(raw, field)
        if (value < 0) fail(SaveError.OutOfBounds(field, raw))
        return value
    }

    private fun fail(error: SaveError): Nothing = throw DecodeFailure(error)

    private class DecodeFailure(val error: SaveError) : RuntimeException()

    private val SLOT_NAME_REGEX: Regex = Regex("[A-Za-z0-9_-]{1,64}")
}
