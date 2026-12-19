package com.kaiser.promanager.state

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kaiser.promanager.core.competition.CompetitionDefinitions
import com.kaiser.promanager.core.competition.GameDate
import com.kaiser.promanager.core.data.DataPackage
import com.kaiser.promanager.core.data.DataPackageCodec
import com.kaiser.promanager.core.data.DataPackageEditCommand
import com.kaiser.promanager.core.data.DataPackageEditError
import com.kaiser.promanager.core.data.DataPackageEditResult
import com.kaiser.promanager.core.data.DataPackageEditor
import com.kaiser.promanager.core.data.LoadedDataPackage
import com.kaiser.promanager.core.match.AggregateScoreBeforeMatch
import com.kaiser.promanager.core.match.MatchSide
import com.kaiser.promanager.core.model.PlayerId
import com.kaiser.promanager.core.management.ManagementContext
import com.kaiser.promanager.core.management.ManagementEngine
import com.kaiser.promanager.core.model.CareerState
import com.kaiser.promanager.core.model.ClubId
import com.kaiser.promanager.core.presentation.career.CareerCreationDraft
import com.kaiser.promanager.core.presentation.career.CareerCreationEngine
import com.kaiser.promanager.core.presentation.career.CareerCreationResult
import com.kaiser.promanager.core.presentation.career.CreatedCareer
import com.kaiser.promanager.core.presentation.career.HomeDashboard
import com.kaiser.promanager.core.presentation.career.HomeDashboardModel
import com.kaiser.promanager.core.presentation.readmodel.NavigationModel
import com.kaiser.promanager.core.presentation.readmodel.NavigationState
import com.kaiser.promanager.core.presentation.readmodel.ReadModelContext
import com.kaiser.promanager.core.presentation.readmodel.ScreenDestination
import com.kaiser.promanager.core.presentation.saves.DeleteSlotCommand
import com.kaiser.promanager.core.presentation.saves.DeleteSlotResult
import com.kaiser.promanager.core.presentation.saves.ExportSaveResult
import com.kaiser.promanager.core.presentation.saves.ImportPreviewResult
import com.kaiser.promanager.core.presentation.saves.ImportSaveToSlotCommand
import com.kaiser.promanager.core.presentation.saves.ImportToSlotResult
import com.kaiser.promanager.core.presentation.saves.LoadSlotResult
import com.kaiser.promanager.core.presentation.saves.SaveMetadata
import com.kaiser.promanager.core.presentation.saves.SaveSlotId
import com.kaiser.promanager.core.presentation.saves.SaveSlotService
import com.kaiser.promanager.core.presentation.saves.SaveSlotState
import com.kaiser.promanager.core.presentation.saves.SaveToSlotResult
import com.kaiser.promanager.core.presentation.saves.SaveWorldToSlotCommand
import com.kaiser.promanager.core.presentation.theme.VisualTheme
import com.kaiser.promanager.core.presentation.theme.VisualThemes
import com.kaiser.promanager.core.model.TacticalPresets
import com.kaiser.promanager.core.rng.RngStream
import com.kaiser.promanager.core.season.AdvanceOptions
import com.kaiser.promanager.core.season.AdvanceStop
import com.kaiser.promanager.core.season.EventAdvancePlanner
import com.kaiser.promanager.core.season.MatchEngineResultProvider
import com.kaiser.promanager.core.season.MatchResultProvider
import com.kaiser.promanager.core.season.ProvidedMatchResult
import com.kaiser.promanager.core.season.ScheduledMatch
import com.kaiser.promanager.core.season.SeasonWorldState
import com.kaiser.promanager.core.season.WorldMatchEngineResultProvider
import com.kaiser.promanager.core.text.PtBrFormat
import com.kaiser.promanager.core.tactics.MatchLineupResult
import com.kaiser.promanager.core.tactics.TacticsCommand
import com.kaiser.promanager.core.tactics.TacticsEngine
import com.kaiser.promanager.core.tactics.TacticsResult
import com.kaiser.promanager.data.FileSaveSlotStorage
import com.kaiser.promanager.data.PackageLoader
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/** Fase do app fora/dentro da carreira. Sem drawer fora da carreira. */
sealed interface AppPhase {
    data object Booting : AppPhase
    data class PackageError(val messagePt: String) : AppPhase
    data object Menu : AppPhase
    data object Slots : AppPhase
    data object Creating : AppPhase
    data object InCareer : AppPhase
}

/**
 * Estado do app e única ponte tela -> núcleo.
 *
 * Regra da especificação: tela lê modelo de leitura imutável e dispara
 * comando validado; nenhuma regra de jogo mora aqui. Este holder só guarda
 * o mundo corrente, chama o motor certo em thread de fundo (avanço de dias
 * e criação de mundo são pesados para a thread de UI no Redmi 12) e grava
 * o autosave no slot da carreira após comando aceito.
 *
 * Sem ViewModel/coroutines neste scaffold: estado Compose + executor
 * simples. Se a navegação crescer, a troca é local a este arquivo.
 */
class AppHolder(private val appContext: Context) {

    var phase by mutableStateOf<AppPhase>(AppPhase.Booting)
        private set
    var theme by mutableStateOf<VisualTheme>(VisualThemes.default)
        private set
    var destination by mutableStateOf(ScreenDestination.HOME)
    var busyLabel by mutableStateOf<String?>(null)
        private set
    var errorMessage by mutableStateOf<String?>(null)
    var noticeMessage by mutableStateOf<String?>(null)
    var slots by mutableStateOf<List<SaveSlotState>>(emptyList())
        private set
    var draft by mutableStateOf<CareerCreationDraft?>(null)
        private set
    var world by mutableStateOf<SeasonWorldState?>(null)
        private set

    /** Partida assistida aberta durante o avanço; substitui o shell. */
    var liveMatch by mutableStateOf<LiveMatch?>(null)
        private set

    /** Perfil completo aberto (tela própria sobre o shell). */
    var fullProfilePlayerId by mutableStateOf<PlayerId?>(null)

    /** Pacote editado nesta sessão (vale na próxima abertura do app). */
    var editedPackage by mutableStateOf<DataPackage?>(null)
        private set

    private var loaded: LoadedDataPackage? = null
    private var slotService: SaveSlotService? = null
    private var currentSlot: SaveSlotId? = null

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    val isBusy: Boolean get() = busyLabel != null
    val dataPackage: LoadedDataPackage? get() = loaded

    fun boot() {
        if (phase != AppPhase.Booting) return
        busyLabel = "Carregando o pacote de dados…"
        executor.execute {
            // Throwable, não só Exception: OutOfMemoryError e outros
            // Error na carga do pacote derrubavam o app na abertura sem
            // tela nenhuma. Qualquer falha do boot vira PackageError
            // legível, com classe e mensagem para diagnóstico.
            try {
                when (val result = PackageLoader.load(appContext)) {
                    is PackageLoader.Result.Failure -> mainHandler.post {
                        phase = AppPhase.PackageError(result.messagePt)
                        busyLabel = null
                    }
                    is PackageLoader.Result.Success -> {
                        val service = SaveSlotService(
                            storage = FileSaveSlotStorage(
                                File(appContext.filesDir, "saves"),
                            ),
                            dataPackage = result.loaded.dataPackage,
                        )
                        val listedSlots = service.listSlots()
                        // Estado Compose só é escrito na main thread.
                        mainHandler.post {
                            loaded = result.loaded
                            if (result.editedPackage) {
                                editedPackage = result.loaded.dataPackage
                            }
                            result.warningPt?.let { noticeMessage = it }
                            slotService = service
                            slots = listedSlots
                            phase = AppPhase.Menu
                            busyLabel = null
                        }
                    }
                }
            } catch (failure: Throwable) {
                mainHandler.post {
                    phase = AppPhase.PackageError(
                        "Falha ao abrir o jogo " +
                            "(${failure.javaClass.simpleName}: " +
                            "${failure.message ?: "sem mensagem"}). " +
                            "Seus saves não foram alterados.",
                    )
                    busyLabel = null
                }
            }
        }
    }

    // ------------------------------------------------------------ leitura

    fun readContext(): ReadModelContext? {
        val currentWorld = world ?: return null
        val pkg = loaded ?: return null
        return ReadModelContext(
            world = currentWorld,
            clubBases = pkg.clubs,
            playerBases = pkg.players,
            leagueBases = pkg.leagues,
        )
    }

    fun navigation(): NavigationState? =
        world?.let { NavigationModel.from(it, destination) }

    fun dashboard(): HomeDashboard? {
        val currentWorld = world ?: return null
        val pkg = loaded ?: return null
        return HomeDashboardModel.from(currentWorld, pkg.clubs, pkg.players)
    }

    fun managementContext(): ManagementContext? {
        val currentWorld = world ?: return null
        val pkg = loaded ?: return null
        return ManagementContext(
            date = currentWorld.currentDate,
            competitions = currentWorld.competitions,
            leagueMemberships = currentWorld.leagueMemberships,
            estadualMemberships = currentWorld.estadualMemberships,
            clubBases = pkg.clubs,
            playerBases = pkg.players + currentWorld.career.generatedPlayers,
            playerAges = currentWorld.playerAges,
        )
    }

    private fun advanceOptions(): AdvanceOptions {
        val pkg = requireNotNull(loaded)
        // Mesma ligação completa que CareerCreationEngine.confirm entrega
        // em CreatedCareer.advanceOptions; carreira carregada de save usa
        // a mesma, para nenhum sistema desligar ao reabrir o jogo.
        return AdvanceOptions(
            playerBases = pkg.players,
            clubBases = pkg.clubs,
            leagueBases = pkg.leagues,
            peopleEnabled = true,
            financeEnabled = true,
            marketEnabled = true,
            aiMarketEnabled = true,
            developmentEnabled = true,
            aiScoutingEnabled = true,
            managementEnabled = true,
            aiStaffEnabled = true,
            retirementEnabled = true,
        )
    }

    // ------------------------------------------------------------- slots

    fun openSlots() {
        refreshSlots()
        phase = AppPhase.Slots
    }

    fun backToMenu() {
        refreshSlots()
        phase = AppPhase.Menu
    }

    private fun refreshSlots() {
        // Listar decodifica os saves: fora da thread de UI, e depois de
        // qualquer autosave já enfileirado no mesmo executor.
        val service = slotService ?: return
        executor.execute { slots = service.listSlots() }
    }

    /** Sai da carreira (com autosave) direto para a tela de slots. */
    fun openSlotsFromCareer() {
        autosave()
        world = null
        currentSlot = null
        fullProfilePlayerId = null
        openSlots()
    }

    /** Continuar: slot ocupado mais recente pela data do jogo. */
    fun mostRecentOccupiedSlot(): SaveSlotState.Occupied? =
        slots.filterIsInstance<SaveSlotState.Occupied>()
            .maxByOrNull { it.metadata.gameDate.epochDay }

    fun loadSlot(slot: SaveSlotId) {
        val service = slotService ?: return
        runAsync("Abrindo a carreira…") {
            when (val result = service.load(slot)) {
                is LoadSlotResult.Success -> {
                    world = result.world
                    currentSlot = slot
                    destination = ScreenDestination.HOME
                    theme = result.world.career.managerThemeId
                        ?.let { VisualThemes.byId(it) }
                        ?: VisualThemes.default
                    phase = AppPhase.InCareer
                }
                is LoadSlotResult.Failure ->
                    errorMessage = result.error.messagePtBr
            }
        }
    }

    fun deleteSlot(slot: SaveSlotId) {
        val service = slotService ?: return
        runAsync("Apagando o save…") {
            when (val result = service.delete(
                DeleteSlotCommand(slot, confirmDeletion = true),
            )) {
                is DeleteSlotResult.Success -> {
                    refreshSlots()
                    noticeMessage = "Save apagado."
                }
                is DeleteSlotResult.Failure ->
                    errorMessage = result.error.messagePtBr
            }
        }
    }

    // ------------------------------------------------------- nova carreira

    fun startCreation() {
        val pkg = loaded ?: return
        if (slots.none { it is SaveSlotState.Empty }) {
            errorMessage = "Todos os slots estão ocupados. Apague uma " +
                "carreira em Carreiras antes de criar outra."
            return
        }
        runAsync("Preparando a nova carreira…") {
            val careerId = "carreira-" + System.currentTimeMillis()
            val input = CareerCreationEngine.inputFromLoadedPackageCanonical(
                loaded = pkg,
                careerId = careerId,
                seed = System.nanoTime(),
                startDate = GameDate(2026, 7, 1),
            )
            when (input) {
                is CareerCreationResult.Failure ->
                    errorMessage = input.error.message
                is CareerCreationResult.Success ->
                    when (val started = CareerCreationEngine.start(input.value)) {
                        is CareerCreationResult.Failure ->
                            errorMessage = started.error.message
                        is CareerCreationResult.Success -> {
                            draft = started.value
                            phase = AppPhase.Creating
                        }
                    }
            }
        }
    }

    fun updateDraft(newDraft: CareerCreationDraft) {
        draft = newDraft
    }

    fun cancelCreation() {
        draft = null
        backToMenu()
    }

    /** Confirma o rascunho em thread de fundo (gera o mundo inteiro). */
    fun confirmFromDraft(currentDraft: CareerCreationDraft) {
        runAsync("Criando o mundo da carreira…") {
            when (val result = CareerCreationEngine.confirm(currentDraft)) {
                is CareerCreationResult.Success -> confirmCreation(result.value)
                is CareerCreationResult.Failure ->
                    errorMessage = result.error.message
            }
        }
    }

    fun confirmCreation(created: CreatedCareer) {
        val emptySlot = slots.filterIsInstance<SaveSlotState.Empty>()
            .firstOrNull()?.slot
        world = created.world
        theme = VisualThemes.byId(created.profile.themeId)
            ?: VisualThemes.default
        destination = ScreenDestination.HOME
        draft = null
        phase = AppPhase.InCareer
        if (emptySlot == null) {
            errorMessage = "Carreira criada, mas não havia slot livre para " +
                "gravar. Ela está aberta só nesta sessão."
        } else {
            currentSlot = emptySlot
            autosave()
        }
        noticeMessage = created.interviewDetail
    }

    // ----------------------------------------------------------- comandos

    /**
     * Avanço por eventos (item 26 do playtest): para no próximo evento
     * relevante — jogo do usuário, abertura/fechamento de janela,
     * segunda de treino/relatório, prazo de decisão/proposta/
     * negociação/objetivo, retorno de lesão relevante — e interrompe
     * no dia em que nascer evento que exige decisão, sem passar dele.
     * A regra mora no núcleo ([EventAdvancePlanner]); aqui só se
     * declara o destino no rótulo do botão e se executa o comando.
     *
     * Jogo do usuário na parada abre a partida assistida 2D: o provedor
     * intercepta exatamente aquele jogo dentro da progressão (mesma
     * entrada, mesmo stream de RNG, consequências do mesmo detalhe),
     * segura o avanço enquanto o usuário assiste/ajusta e só então entrega
     * o resultado final. Fechar o app no meio não grava nada: o autosave
     * continua sendo o de antes do avanço.
     */
    fun advanceStop(): AdvanceStop? =
        world?.let { EventAdvancePlanner.plannedStop(it) }

    /** Data da próxima parada planejada (evento emergente pode parar antes). */
    fun advanceTarget(): GameDate? = advanceStop()?.date

    /** A parada planejada é dia de jogo do usuário? */
    fun advanceOpensUserMatch(): Boolean =
        advanceStop()?.opensUserMatch == true

    fun advance() {
        val currentWorld = world ?: return
        val pkg = loaded ?: return
        val target = advanceTarget() ?: return
        runAsync("Avançando para $target…") {
            try {
                val result = EventAdvancePlanner.advanceToNextEvent(
                    world = currentWorld,
                    provider = AssistedAwareProvider(pkg),
                    options = advanceOptions(),
                )
                world = result.world
                noticeMessage = result.stop.summaryPtBr() +
                    " · " + PtBrFormat.date(result.stop.date)
                autosave()
            } finally {
                liveMatch = null
            }
        }
    }

    /**
     * Provedor do avanço: fundo agregado pelo caminho do mundo; jogo do
     * clube do usuário vira sessão assistida e espera o apito final da
     * tela. Times montados como no [WorldMatchEngineResultProvider]:
     * escalação garantida pelo núcleo (reparo do auxiliar incluso) e
     * preset vigente do clube por cima.
     */
    private inner class AssistedAwareProvider(
        private val pkg: LoadedDataPackage,
    ) : MatchResultProvider {
        private val aggregate = WorldMatchEngineResultProvider(pkg.players)

        override fun result(
            match: ScheduledMatch,
            rng: RngStream,
        ): com.kaiser.promanager.core.season.MatchOutcome =
            detailedResult(
                match, career = null, rng = rng,
                aggregateBefore = AggregateScoreBeforeMatch.NONE,
            ).outcome

        override fun detailedResult(
            match: ScheduledMatch,
            career: CareerState?,
            rng: RngStream,
            aggregateBefore: AggregateScoreBeforeMatch,
        ): ProvidedMatchResult {
            val userClubId = career?.currentClubId
            val isUserMatch = userClubId != null &&
                (match.homeClubId == userClubId ||
                    match.awayClubId == userClubId)
            if (!isUserMatch || career == null) {
                return aggregate.detailedResult(
                    match, career, rng, aggregateBefore,
                )
            }
            val home = teamFromCareer(career, match, match.homeClubId)
            val away = teamFromCareer(career, match, match.awayClubId)
            val session = MatchEngineResultProvider.assistedSession(
                match, home, away, rng, aggregateBefore,
            )
            val latch = CountDownLatch(1)
            val live = LiveMatch(
                match = match,
                session = session,
                competitionName =
                    CompetitionDefinitions.byId(match.competitionId)?.name,
                homeName = pkg.clubs[match.homeClubId]?.name
                    ?: match.homeClubId.value.toString(),
                awayName = pkg.clubs[match.awayClubId]?.name
                    ?: match.awayClubId.value.toString(),
                homeShortName = pkg.clubs[match.homeClubId]?.shortName
                    ?: match.homeClubId.value.toString().take(3).uppercase(),
                awayShortName = pkg.clubs[match.awayClubId]?.shortName
                    ?: match.awayClubId.value.toString().take(3).uppercase(),
                homeColorArgb = pkg.clubs[match.homeClubId]
                    ?.primaryColorArgb ?: 0,
                awayColorArgb = pkg.clubs[match.awayClubId]
                    ?.primaryColorArgb ?: 0,
                userSide = if (match.homeClubId == userClubId) {
                    MatchSide.HOME
                } else {
                    MatchSide.AWAY
                },
                doneLatch = latch,
            )
            mainHandler.post { liveMatch = live }
            latch.await()
            return MatchEngineResultProvider.finishAssisted(match, session)
        }

        private fun teamFromCareer(
            career: CareerState,
            match: ScheduledMatch,
            clubId: ClubId,
        ): com.kaiser.promanager.core.match.TeamMatchInput {
            val preset = TacticalPresets.byId(
                career.clubs[clubId]?.tacticalPresetId ?: "",
            )
            val lineup = when (
                val result = TacticsEngine.ensureForMatch(
                    career,
                    pkg.players,
                    clubId,
                    match.competitionId,
                )
            ) {
                is MatchLineupResult.Success -> result.lineup
                is MatchLineupResult.Failure -> error(
                    "escalação impossível para o jogo ${match.id}: " +
                        result.error.message,
                )
            }
            return if (preset == null || preset == lineup.team.preset) {
                lineup.team
            } else {
                lineup.team.copy(preset = preset)
            }
        }
    }

    /**
     * Comando de carreira genérico: a tela monta o comando do núcleo, o
     * holder executa fora da thread de UI, troca a carreira só no aceite e
     * grava o autosave. Recusa tipada vira erro visível, sem mutar nada.
     */
    fun careerCommand(
        label: String,
        block: (
            career: CareerState,
            context: ManagementContext,
            pkg: LoadedDataPackage,
        ) -> CareerCommandOutcome,
    ) {
        val currentWorld = world ?: return
        val pkg = loaded ?: return
        val context = managementContext() ?: return
        runAsync(label) {
            when (val outcome = block(currentWorld.career, context, pkg)) {
                is CareerCommandOutcome.Success -> {
                    world = currentWorld.copy(career = outcome.career)
                    outcome.detail?.takeIf { it.isNotBlank() }
                        ?.let { noticeMessage = it }
                    autosave()
                }
                is CareerCommandOutcome.Failure ->
                    errorMessage = outcome.message
            }
        }
    }

    fun markMessageRead(sourceKey: String) {
        val currentWorld = world ?: return
        world = currentWorld.copy(
            career = ManagementEngine.markMessageRead(
                currentWorld.career, sourceKey,
            ),
        )
        autosave()
    }

    fun markAllMessagesRead() {
        val currentWorld = world ?: return
        world = currentWorld.copy(
            career = ManagementEngine.markAllMessagesRead(currentWorld.career),
        )
        autosave()
    }

    fun applyTactics(command: TacticsCommand) {
        val currentWorld = world ?: return
        val pkg = loaded ?: return
        runAsync("Aplicando tática…") {
            when (val result = TacticsEngine.apply(
                career = currentWorld.career,
                playerBases = pkg.players,
                command = command,
            )) {
                is TacticsResult.Success -> {
                    world = currentWorld.copy(career = result.career)
                    noticeMessage = result.explanations.firstOrNull()
                        ?: "Tática aplicada."
                    autosave()
                }
                is TacticsResult.Failure ->
                    errorMessage = result.error.message
            }
        }
    }

    /** Tema vale na hora e grava o id na carreira (nunca o índice). */
    fun selectTheme(newTheme: VisualTheme) {
        theme = newTheme
        val currentWorld = world ?: return
        world = currentWorld.copy(
            career = currentWorld.career.copy(managerThemeId = newTheme.id),
        )
        autosave()
    }

    // ------------------------------------------------- exportar/importar

    /** Envelope do slot pronto para o SAF gravar onde o usuário escolher. */
    fun exportSlot(
        slot: SaveSlotId,
        onReady: (envelopeText: String, suggestedFileName: String) -> Unit,
    ) {
        val service = slotService ?: return
        runAsync("Preparando a exportação…") {
            when (val result = service.exportSlot(slot)) {
                is ExportSaveResult.Success -> mainHandler.post {
                    onReady(result.envelopeText, result.suggestedFileName)
                }
                is ExportSaveResult.Failure ->
                    errorMessage = result.error.messagePtBr
            }
        }
    }

    /** Prévia validada do arquivo escolhido, sem tocar em slot algum. */
    fun previewImport(
        envelopeText: String,
        onPreview: (SaveMetadata) -> Unit,
    ) {
        val service = slotService ?: return
        runAsync("Validando o arquivo…") {
            when (val result = service.previewImport(envelopeText)) {
                is ImportPreviewResult.Success -> mainHandler.post {
                    onPreview(result.metadata)
                }
                is ImportPreviewResult.Failure -> errorMessage =
                    result.error.messagePtBr +
                        " Nenhum slot foi alterado."
            }
        }
    }

    fun importToSlot(
        slot: SaveSlotId,
        envelopeText: String,
        confirmOverwrite: Boolean,
    ) {
        val service = slotService ?: return
        runAsync("Importando a carreira…") {
            when (
                val result = service.importToSlot(
                    ImportSaveToSlotCommand(slot, envelopeText, confirmOverwrite),
                )
            ) {
                is ImportToSlotResult.Success -> {
                    refreshSlots()
                    noticeMessage = "Carreira importada para " +
                        slot.labelPtBr + ": " +
                        result.metadata.summaryPtBr()
                }
                is ImportToSlotResult.Failure -> errorMessage =
                    result.error.messagePtBr +
                        " O slot atual ficou intacto."
            }
        }
    }

    // ------------------------------------------------------------ editor

    /**
     * Aplica edição do pacote: gera pacote versionado validado pelo núcleo
     * e grava em `dados/pacote-editado.json` no armazenamento do app. Save
     * em andamento nunca é tocado; o pacote editado vale na próxima
     * abertura (carreiras novas), declarado na tela do editor.
     */
    fun applyEditorEdit(command: DataPackageEditCommand) {
        val base = editedPackage ?: loaded?.dataPackage ?: return
        runAsync("Validando a edição do pacote…") {
            when (val result = DataPackageEditor.apply(base, command)) {
                is DataPackageEditResult.Success -> {
                    val file = editedPackageFile()
                    file.parentFile?.mkdirs()
                    file.writeText(
                        DataPackageCodec.encode(result.dataPackage),
                        Charsets.UTF_8,
                    )
                    editedPackage = result.dataPackage
                    noticeMessage = "Pacote editado (conteúdo " +
                        "${result.dataPackage.contentVersion}): " +
                        result.changelogEntry +
                        ". Vale na próxima abertura do app; seu save " +
                        "não foi tocado."
                }
                is DataPackageEditResult.Failure ->
                    errorMessage = editorErrorPt(result.error)
            }
        }
    }

    /** Volta ao pacote instalado do asset na próxima abertura. */
    fun restoreOriginalPackage() {
        runAsync("Restaurando o pacote original…") {
            editedPackageFile().delete()
            editedPackage = null
            noticeMessage = "Pacote editado removido. Na próxima abertura " +
                "vale o pacote original instalado."
        }
    }

    private fun editedPackageFile(): File =
        File(appContext.filesDir, PackageLoader.EDITED_RELATIVE_PATH)

    private fun editorErrorPt(error: DataPackageEditError): String =
        when (error) {
            is DataPackageEditError.PlayerNotFound ->
                "Jogador não encontrado no pacote: ${error.playerId}."
            is DataPackageEditError.ClubNotFound ->
                "Clube não encontrado no pacote: ${error.clubId}."
            is DataPackageEditError.LeagueNotFound ->
                "Liga não encontrada no pacote: ${error.leagueId}."
            is DataPackageEditError.DuplicatePlayerId ->
                "Já existe jogador com o id ${error.playerId}."
            is DataPackageEditError.DuplicateClubId ->
                "Já existe clube com o id ${error.clubId}."
            is DataPackageEditError.NoChanges ->
                "Nenhum campo mudou: nada foi gravado."
            is DataPackageEditError.ValidationFailed ->
                "A edição quebraria o pacote (" +
                    "${error.violations.size} violação(ões)): " +
                    error.violations.take(3).joinToString(" ") {
                        it.toString()
                    }
        }

    fun exitToMenu() {
        autosave()
        world = null
        currentSlot = null
        backToMenu()
    }

    // -------------------------------------------------------------- infra

    private fun autosave() {
        val currentWorld = world ?: return
        val service = slotService ?: return
        val slot = currentSlot ?: return
        val pkg = loaded ?: return
        executor.execute {
            val result = service.save(
                SaveWorldToSlotCommand(
                    slot = slot,
                    world = currentWorld,
                    contentVersion = pkg.contentVersion,
                    confirmOverwrite = true,
                ),
            )
            if (result is SaveToSlotResult.Failure) {
                mainHandler.post {
                    errorMessage = "Não foi possível gravar o save: " +
                        result.error.messagePtBr
                }
            }
        }
    }

    private fun runAsync(label: String, block: () -> Unit) {
        if (isBusy) return
        busyLabel = label
        executor.execute {
            try {
                block()
            } catch (failure: Throwable) {
                mainHandler.post {
                    errorMessage = "Algo falhou " +
                        "(${failure.javaClass.simpleName}: " +
                        "${failure.message ?: "sem mensagem"}). " +
                        "Seu save não foi alterado."
                }
            } finally {
                mainHandler.post { busyLabel = null }
            }
        }
    }

    /** Aplica uma carreira nova vinda de comando de gestão, com autosave. */
    fun replaceCareer(career: CareerState, detail: String?) {
        val currentWorld = world ?: return
        world = currentWorld.copy(career = career)
        if (!detail.isNullOrBlank()) noticeMessage = detail
        autosave()
    }

    val userClubId: ClubId? get() = world?.career?.currentClubId
}
