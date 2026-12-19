package com.kaiser.promanager.core.presentation.commentary

import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.CHANCE
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.FULL_TIME
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.GOAL
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.HALF_TIME
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.INJURY
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.OPENING
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.PRESET_CHANGE
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.RED_CARD
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.SHOOTOUT
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.SUBSTITUTION
import com.kaiser.promanager.core.presentation.commentary.CommentaryKind.YELLOW_CARD
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.ASSIST
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.BIG_CHANCE
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.BLOCKED
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.COUNTER
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.COUNTER_STYLE
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.EARLY
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.EQUALIZER
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.EXTEND_LEAD
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.FORCED_SUBSTITUTION
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.FULL_TIME_DRAW
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.FULL_TIME_WINNER
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.GO_AHEAD
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.HALF_TIME_DRAW
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.HALF_TIME_LEAD
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.HAT_TRICK_OF_PLAYER
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.HIGH_TURNOVER
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.LATE
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.LOW_XG
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.OFF_TARGET
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.PRESETS_KNOWN
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.PRESSING_STYLE
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.REDUCE_DEFICIT
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.SAVED
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.SECOND_GOAL_OF_PLAYER
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.SECOND_YELLOW
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.SET_PIECE
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.STRAIGHT_RED
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.TEAM_PRESSURE
import com.kaiser.promanager.core.presentation.commentary.CommentaryTag.WOODWORK

/**
 * Um modelo de frase do catálogo, como dado testável.
 *
 * [requiredTags] são fatos de contexto que precisam estar presentes para a
 * frase poder ser usada; [pattern] usa marcadores `{nome}` substituídos só
 * por valores vindos da entrada/evento. Modelo cujos marcadores não têm
 * valor (nome ausente, preset desconhecido) fica inelegível naquela frase.
 */
data class CommentaryTemplate(
    val id: String,
    val kind: CommentaryKind,
    val requiredTags: Set<CommentaryTag>,
    val pattern: String,
)

/**
 * Catálogo de frases PT-BR.
 *
 * Frases específicas (empate, virada, gol no fim, chance enorme perdida,
 * contra-ataque, bola parada, pressão alta rendendo recuperação) só entram
 * com a marca de contexto correspondente, derivada do evento e do prefixo.
 * Nenhuma frase cita fato fora do evento: nada de posse, público, clima ou
 * intenção que o motor não registrou.
 */
object CommentaryCatalog {

    /** Marcadores que um modelo pode usar. */
    val ALLOWED_PLACEHOLDERS: Set<String> = setOf(
        "player", "assist", "club", "opponent", "minute", "score", "xg",
        "preset", "homePreset", "awayPreset", "playerOff", "playerOn",
        "injuryType", "weeks", "cause", "leader", "winner", "loser",
        "shootoutScore",
    )

    private fun t(
        id: String,
        kind: CommentaryKind,
        pattern: String,
        vararg tags: CommentaryTag,
    ): CommentaryTemplate = CommentaryTemplate(id, kind, tags.toSet(), pattern)

    val templates: List<CommentaryTemplate> = listOf(
        // ---- Abertura -------------------------------------------------
        t("abertura_1", OPENING, "Bola rolando para {club} e {opponent}!"),
        t("abertura_2", OPENING, "Começa {club} contra {opponent}. Que venha um grande jogo!"),
        t("abertura_3", OPENING, "Apita o árbitro: {club} e {opponent} em campo!"),
        t("abertura_4", OPENING, "É jogo de verdade: {club} de um lado, {opponent} do outro."),
        t("abertura_5", OPENING, "Saída de bola e a partida entre {club} e {opponent} está valendo!"),
        t(
            "abertura_preset_1", OPENING,
            "{club} vem de {homePreset} e {opponent} de {awayPreset}. Bola rolando!",
            PRESETS_KNOWN,
        ),
        t(
            "abertura_preset_2", OPENING,
            "Duelo de estilos: {homePreset} do {club} contra {awayPreset} do {opponent}. Começa o jogo!",
            PRESETS_KNOWN,
        ),
        t(
            "abertura_preset_3", OPENING,
            "{club} aposta no {homePreset}; {opponent}, no {awayPreset}. Apita o árbitro!",
            PRESETS_KNOWN,
        ),

        // ---- Gol: genérico ---------------------------------------------
        t("gol_1", GOAL, "GOOOL do {club}! {player} manda para a rede aos {minute}! {score}."),
        t("gol_2", GOAL, "É do {club}! {player} finaliza e balança as redes! {score}."),
        t("gol_3", GOAL, "{player} guarda! Gol do {club} aos {minute}. {score}."),
        t("gol_4", GOAL, "Bola na rede! {player} marca para o {club}. {score}."),
        t("gol_5", GOAL, "GOOOL! {player} aparece e faz o gol do {club}! {score}."),
        t("gol_6", GOAL, "Tá lá dentro! {player} converte a chance do {club} aos {minute}."),
        t("gol_7", GOAL, "{club} comemora: gol de {player}! Placar: {score}."),
        t("gol_8", GOAL, "Finalização certeira de {player} e o {club} faz o gol! {score}."),
        // Gol com assistência registrada.
        t("gol_assist_1", GOAL, "GOOOL do {club}! {assist} serve e {player} completa para a rede! {score}.", ASSIST),
        t("gol_assist_2", GOAL, "{assist} acha {player}, que não perdoa: gol do {club}! {score}.", ASSIST),
        t("gol_assist_3", GOAL, "Jogada construída: passe de {assist} e gol de {player} para o {club}!", ASSIST),
        t("gol_assist_4", GOAL, "{player} recebe de {assist} e manda para o fundo do gol! {score}.", ASSIST),
        // Gol de empate / para passar à frente / ampliar / diminuir.
        t("gol_empate_1", GOAL, "EMPATE! {player} deixa tudo igual para o {club} aos {minute}! {score}.", EQUALIZER),
        t("gol_empate_2", GOAL, "{player} empata o jogo para o {club}! {score}.", EQUALIZER),
        t("gol_empate_3", GOAL, "Tá tudo igual! Gol de {player} e o {club} busca o empate. {score}.", EQUALIZER),
        t("gol_empate_4", GOAL, "GOOOL do empate! {player} iguala o placar para o {club}!", EQUALIZER),
        t("gol_frente_1", GOAL, "{player} coloca o {club} na frente aos {minute}! {score}.", GO_AHEAD),
        t("gol_frente_2", GOAL, "GOOOL! {club} passa à frente com gol de {player}! {score}.", GO_AHEAD),
        t("gol_frente_3", GOAL, "Desempata o jogo: {player} faz para o {club}. {score}.", GO_AHEAD),
        t("gol_frente_4", GOAL, "{club} na frente! {player} quebra o empate aos {minute}.", GO_AHEAD),
        t("gol_amplia_1", GOAL, "{player} amplia para o {club}! {score}.", EXTEND_LEAD),
        t("gol_amplia_2", GOAL, "Mais um do {club}! {player} aumenta a vantagem. {score}.", EXTEND_LEAD),
        t("gol_amplia_3", GOAL, "GOOOL! {club} faz mais um, agora com {player}. {score}.", EXTEND_LEAD),
        t("gol_amplia_4", GOAL, "{player} deixa o {club} ainda mais confortável no placar: {score}.", EXTEND_LEAD),
        t("gol_diminui_1", GOAL, "{player} diminui para o {club}. {score}.", REDUCE_DEFICIT),
        t("gol_diminui_2", GOAL, "Gol do {club} com {player}, que encosta no placar: {score}.", REDUCE_DEFICIT),
        t("gol_diminui_3", GOAL, "{club} volta para o jogo: {player} marca aos {minute}. {score}.", REDUCE_DEFICIT),
        // Gol cedo / no fim.
        t("gol_cedo_1", GOAL, "Começo fulminante! {player} abre o placar para o {club} aos {minute}!", EARLY),
        t("gol_cedo_2", GOAL, "Mal começou e já tem gol: {player}, para o {club}! {score}.", EARLY),
        t("gol_cedo_3", GOAL, "{club} sai na frente logo cedo com {player}. {score}.", EARLY),
        t("gol_fim_1", GOAL, "NO FIM! {player} marca para o {club} aos {minute}! {score}.", LATE),
        t("gol_fim_2", GOAL, "Gol nos minutos finais: {player} faz para o {club}! {score}.", LATE),
        t("gol_fim_3", GOAL, "Aos {minute}, {player} balança a rede para o {club}! {score}.", LATE),
        t("gol_fim_4", GOAL, "É agora ou nunca — e {player} guarda para o {club}! {score}.", LATE),
        // Qualidade da chance.
        t("gol_chance_clara_1", GOAL, "Chance claríssima e {player} não desperdiça: gol do {club}! {score}.", BIG_CHANCE),
        t("gol_chance_clara_2", GOAL, "{player} tinha tudo para marcar — e marcou! Gol do {club}.", BIG_CHANCE),
        t("gol_chance_clara_3", GOAL, "Na cara do gol, {player} guarda para o {club}. {score}.", BIG_CHANCE),
        t("gol_improvavel_1", GOAL, "De onde ninguém esperava! {player} faz um gol improvável para o {club}! {score}.", LOW_XG),
        t("gol_improvavel_2", GOAL, "Chance de xG {xg} e {player} transforma em gol do {club}!", LOW_XG),
        t("gol_improvavel_3", GOAL, "{player} tira um gol de um lance difícil para o {club}. {score}.", LOW_XG),
        // Zona/estilo.
        t("gol_contra_1", GOAL, "Contra-ataque mortal! {player} finaliza e faz o gol do {club}. {score}.", COUNTER),
        t("gol_contra_2", GOAL, "Na transição rápida, {player} guarda para o {club}!", COUNTER),
        t("gol_contra_3", GOAL, "{club} pega a defesa desarrumada e {player} marca no contra-ataque.", COUNTER),
        t("gol_bola_parada_1", GOAL, "Na bola parada, {player} marca para o {club}! {score}.", SET_PIECE),
        t("gol_bola_parada_2", GOAL, "Bola parada é arma: gol de {player} para o {club}.", SET_PIECE),
        t("gol_bola_parada_3", GOAL, "{club} aproveita a bola parada e {player} balança a rede!", SET_PIECE),
        t("gol_pressao_1", GOAL, "A pressão alta rendeu! Recuperação no campo de ataque e gol de {player} para o {club}.", PRESSING_STYLE, HIGH_TURNOVER),
        t("gol_pressao_2", GOAL, "Roubada alta e rede balançando: {player} faz para o {club}!", PRESSING_STYLE, HIGH_TURNOVER),
        t("gol_pressao_3", GOAL, "O {club} pressiona, recupera e {player} guarda. {score}.", PRESSING_STYLE, HIGH_TURNOVER),
        t("gol_recuperacao_1", GOAL, "Recuperação no campo de ataque e {player} não perdoa: gol do {club}!", HIGH_TURNOVER),
        t("gol_recuperacao_2", GOAL, "{club} rouba a bola perto da área e {player} marca. {score}.", HIGH_TURNOVER),
        t("gol_estilo_contra_1", GOAL, "É o contra-ataque do {club} funcionando: gol de {player}!", COUNTER_STYLE, COUNTER),
        t("gol_estilo_contra_2", GOAL, "O plano do {club} aparece no lance: transição e gol de {player}.", COUNTER_STYLE, COUNTER),
        // Sequência do jogador/time.
        t("gol_segundo_1", GOAL, "É o segundo dele no jogo! {player} marca de novo para o {club}. {score}.", SECOND_GOAL_OF_PLAYER),
        t("gol_segundo_2", GOAL, "{player} faz o segundo gol dele na partida pelo {club}!", SECOND_GOAL_OF_PLAYER),
        t("gol_segundo_3", GOAL, "De novo {player}! Segundo gol dele para o {club}. {score}.", SECOND_GOAL_OF_PLAYER),
        t("gol_hattrick_1", GOAL, "HAT-TRICK de {player}! Terceiro gol dele para o {club}. {score}.", HAT_TRICK_OF_PLAYER),
        t("gol_hattrick_2", GOAL, "Três vezes {player}! O {club} comemora o terceiro gol do seu artilheiro no jogo.", HAT_TRICK_OF_PLAYER),
        t("gol_hattrick_3", GOAL, "{player} completa o hat-trick pelo {club} aos {minute}!", HAT_TRICK_OF_PLAYER),
        t("gol_pressao_time_1", GOAL, "A insistência do {club} é premiada: gol de {player}! {score}.", TEAM_PRESSURE),
        t("gol_pressao_time_2", GOAL, "De tanto chegar, o {club} marca com {player}. {score}.", TEAM_PRESSURE),
        t("gol_pressao_time_3", GOAL, "{club} vinha criando e agora guarda: {player} faz o gol!", TEAM_PRESSURE),

        // ---- Chance sem gol ---------------------------------------------
        t("chance_defesa_1", CHANCE, "{player} finaliza e o goleiro do {opponent} defende!", SAVED),
        t("chance_defesa_2", CHANCE, "Defesa do goleiro! {player} bate e para no arqueiro do {opponent}.", SAVED),
        t("chance_defesa_3", CHANCE, "{club} chega com {player}, mas o goleiro salva o {opponent}.", SAVED),
        t("chance_defesa_4", CHANCE, "Espalma o goleiro do {opponent} na finalização de {player}!", SAVED),
        t("chance_defesa_5", CHANCE, "{player} tenta para o {club} e o goleiro fica com ela.", SAVED),
        t("chance_defesa_6", CHANCE, "Boa chegada do {club}: {player} finaliza e o goleiro defende.", SAVED),
        t("chance_defesa_7", CHANCE, "Finalização de {player} e defesa firme do goleiro do {opponent}.", SAVED),
        t("chance_fora_1", CHANCE, "{player} finaliza para fora. Chance do {club} aos {minute}.", OFF_TARGET),
        t("chance_fora_2", CHANCE, "Passa raspando! {player} manda para fora pelo {club}.", OFF_TARGET),
        t("chance_fora_3", CHANCE, "{club} cria com {player}, mas a bola sai sem direção.", OFF_TARGET),
        t("chance_fora_4", CHANCE, "Finalização de {player} para fora do gol do {opponent}.", OFF_TARGET),
        t("chance_fora_5", CHANCE, "{player} arrisca para o {club} e não acerta o alvo.", OFF_TARGET),
        t("chance_fora_6", CHANCE, "Boa oportunidade do {club} desperdiçada por {player}, para fora.", OFF_TARGET),
        t("chance_fora_7", CHANCE, "{player} tenta de longe para o {club} e manda para fora.", OFF_TARGET),
        t("chance_bloqueio_1", CHANCE, "{player} finaliza e a defesa do {opponent} bloqueia!", BLOCKED),
        t("chance_bloqueio_2", CHANCE, "Bloqueio providencial do {opponent} no chute de {player}.", BLOCKED),
        t("chance_bloqueio_3", CHANCE, "{club} chega com {player}, mas a zaga trava a finalização.", BLOCKED),
        t("chance_bloqueio_4", CHANCE, "A defesa do {opponent} se joga na bola e impede o gol de {player}.", BLOCKED),
        t("chance_bloqueio_5", CHANCE, "Chute de {player} explode na marcação do {opponent}.", BLOCKED),
        t("chance_bloqueio_6", CHANCE, "O {opponent} fecha a porta no chute de {player}.", BLOCKED),
        t("chance_bloqueio_7", CHANCE, "Finalização travada de {player} pela defesa do {opponent}.", BLOCKED),
        t("chance_trave_1", CHANCE, "NA TRAVE! {player} quase marca para o {club}!", WOODWORK),
        t("chance_trave_2", CHANCE, "A bola de {player} beija a trave do {opponent} e não entra!", WOODWORK),
        t("chance_trave_3", CHANCE, "Que lance! {player} acerta a trave pelo {club} aos {minute}.", WOODWORK),
        t("chance_trave_4", CHANCE, "Trave salva o {opponent} na finalização de {player}!", WOODWORK),
        t("chance_trave_5", CHANCE, "{club} chega perto: {player} manda na trave.", WOODWORK),
        t("chance_trave_6", CHANCE, "Explode na trave o chute de {player} pelo {club}!", WOODWORK),
        t("chance_trave_7", CHANCE, "A trave nega o gol de {player} para o {club}.", WOODWORK),
        t("chance_grande_1", CHANCE, "Que chance perdeu o {club}! {player} tinha o gol na frente.", BIG_CHANCE),
        t("chance_grande_2", CHANCE, "Chance de xG {xg} desperdiçada por {player} para o {club}.", BIG_CHANCE),
        t("chance_grande_3", CHANCE, "Era para guardar! {player} perde uma chance claríssima do {club}.", BIG_CHANCE),
        t("chance_grande_4", CHANCE, "{club} cria a melhor chance e {player} não converte.", BIG_CHANCE),
        t("chance_contra_1", CHANCE, "Contra-ataque do {club} e {player} finaliza sem marcar.", COUNTER),
        t("chance_contra_2", CHANCE, "Na transição, {player} chega para o {club}, mas o gol não sai.", COUNTER),
        t("chance_contra_3", CHANCE, "{club} acelera no contra-ataque com {player} e desperdiça.", COUNTER),
        t("chance_bola_parada_1", CHANCE, "Na bola parada, {player} finaliza para o {club} sem marcar.", SET_PIECE),
        t("chance_bola_parada_2", CHANCE, "Bola parada do {club}: {player} tenta e o gol não vem.", SET_PIECE),
        t("chance_bola_parada_3", CHANCE, "{player} leva perigo na bola parada do {club}.", SET_PIECE),
        t("chance_pressao_time_1", CHANCE, "O {club} insiste: mais uma chegada, agora com {player}.", TEAM_PRESSURE),
        t("chance_pressao_time_2", CHANCE, "Pressão do {club} — {player} finaliza de novo.", TEAM_PRESSURE),
        t("chance_pressao_time_3", CHANCE, "{club} acumula chances e {player} tenta outra vez.", TEAM_PRESSURE),
        t("chance_assist_1", CHANCE, "{assist} serve {player}, que finaliza sem marcar para o {club}.", ASSIST),
        t("chance_assist_2", CHANCE, "Passe de {assist} e chance de {player} para o {club}.", ASSIST),
        t("chance_assist_3", CHANCE, "{player} recebe de {assist} e leva perigo ao gol do {opponent}.", ASSIST),

        // ---- Cartões -----------------------------------------------------
        t("amarelo_1", YELLOW_CARD, "Cartão amarelo para {player}, do {club}, aos {minute}."),
        t("amarelo_2", YELLOW_CARD, "{player} é advertido com amarelo pelo {club}."),
        t("amarelo_3", YELLOW_CARD, "Amarelo para {player}. O {club} precisa tomar cuidado."),
        t("amarelo_4", YELLOW_CARD, "O árbitro mostra o amarelo para {player}, do {club}."),
        t("amarelo_5", YELLOW_CARD, "{player} entra na súmula com cartão amarelo aos {minute}."),
        t("amarelo_6", YELLOW_CARD, "Advertência para {player} no {club}."),
        t("amarelo_7", YELLOW_CARD, "Cartão amarelo mostrado a {player}, do {club}, aos {minute}."),
        t("amarelo_segundo_1", YELLOW_CARD, "Segundo amarelo para {player}! O {club} vai ficar com um a menos.", SECOND_YELLOW),
        t("amarelo_segundo_2", YELLOW_CARD, "{player} recebe o segundo amarelo pelo {club}.", SECOND_YELLOW),
        t("amarelo_segundo_3", YELLOW_CARD, "De novo {player} advertido: segundo amarelo e expulsão a caminho.", SECOND_YELLOW),
        t("vermelho_1", RED_CARD, "CARTÃO VERMELHO! {player} está expulso e o {club} fica com um a menos."),
        t("vermelho_2", RED_CARD, "{player} recebe o vermelho aos {minute}. Problema para o {club}."),
        t("vermelho_3", RED_CARD, "Expulsão no {club}: {player} deixa o campo."),
        t("vermelho_4", RED_CARD, "O árbitro expulsa {player}. O {club} terá de se reorganizar."),
        t("vermelho_direto_1", RED_CARD, "Vermelho direto para {player}! O {club} fica com um a menos aos {minute}.", STRAIGHT_RED),
        t("vermelho_direto_2", RED_CARD, "Expulsão direta de {player} pelo {club}.", STRAIGHT_RED),
        t("vermelho_direto_3", RED_CARD, "Sem passar pelo amarelo: {player} está fora do jogo pelo {club}.", STRAIGHT_RED),
        t("vermelho_segundo_1", RED_CARD, "Confirmada a expulsão de {player} pelo segundo amarelo. {club} com um a menos.", SECOND_YELLOW),
        t("vermelho_segundo_2", RED_CARD, "{player} deixa o campo após o segundo amarelo pelo {club}.", SECOND_YELLOW),
        t("vermelho_segundo_3", RED_CARD, "O {club} perde {player}, expulso por dois amarelos.", SECOND_YELLOW),

        // ---- Lesão --------------------------------------------------------
        t("lesao_1", INJURY, "{player} sente e preocupa o {club}: {injuryType}, previsão de {weeks} fora."),
        t("lesao_2", INJURY, "Problema físico para {player}, do {club}. Diagnóstico: {injuryType}."),
        t("lesao_3", INJURY, "{player} deixa o jogo lesionado pelo {club} aos {minute}."),
        t("lesao_4", INJURY, "Lesão de {player} no {club}: {injuryType}, com {weeks} de recuperação prevista."),
        t("lesao_5", INJURY, "O {club} perde {player} por lesão: {injuryType}."),
        t("lesao_6", INJURY, "{player} não consegue continuar pelo {club}. Causa registrada: {cause}."),
        t("lesao_7", INJURY, "Preocupação no {club}: {player} sai com {injuryType}."),

        // ---- Substituição --------------------------------------------------
        t("substituicao_1", SUBSTITUTION, "Mudança no {club}: sai {playerOff}, entra {playerOn} aos {minute}."),
        t("substituicao_2", SUBSTITUTION, "O {club} mexe: {playerOn} no lugar de {playerOff}."),
        t("substituicao_3", SUBSTITUTION, "Substituição no {club}: entra {playerOn}, sai {playerOff}."),
        t("substituicao_4", SUBSTITUTION, "{playerOn} vem para o jogo pelo {club}; {playerOff} deixa o campo."),
        t("substituicao_5", SUBSTITUTION, "Troca no {club} aos {minute}: {playerOff} sai para a entrada de {playerOn}."),
        t("substituicao_6", SUBSTITUTION, "O treinador do {club} chama {playerOn} e tira {playerOff}."),
        t("substituicao_7", SUBSTITUTION, "Nova peça no {club}: {playerOn} entra, {playerOff} sai."),
        t("substituicao_forcada_1", SUBSTITUTION, "Mudança forçada no {club}: sai {playerOff}, entra {playerOn}.", FORCED_SUBSTITUTION),
        t("substituicao_forcada_2", SUBSTITUTION, "Sem opção, o {club} troca {playerOff} por {playerOn}.", FORCED_SUBSTITUTION),
        t("substituicao_forcada_3", SUBSTITUTION, "Substituição obrigatória no {club}: {playerOn} entra no lugar de {playerOff}.", FORCED_SUBSTITUTION),

        // ---- Mudança de preset ---------------------------------------------
        t("preset_1", PRESET_CHANGE, "O {club} muda a postura tática aos {minute}: agora é {preset}."),
        t("preset_2", PRESET_CHANGE, "Ajuste no {club}: o time passa a jogar em {preset}."),
        t("preset_3", PRESET_CHANGE, "O treinador do {club} muda o plano para {preset}."),
        t("preset_4", PRESET_CHANGE, "{club} reorganiza o estilo: {preset} a partir de agora."),
        t("preset_generico_1", PRESET_CHANGE, "O {club} muda a postura tática aos {minute}."),
        t("preset_generico_2", PRESET_CHANGE, "Ajuste tático no {club} aos {minute}."),
        t("preset_generico_3", PRESET_CHANGE, "O treinador do {club} mexe no plano de jogo."),

        // ---- Intervalo ------------------------------------------------------
        t("intervalo_1", HALF_TIME, "Fim do primeiro tempo: {score}."),
        t("intervalo_2", HALF_TIME, "Intervalo de jogo. Placar parcial: {score}."),
        t("intervalo_3", HALF_TIME, "Os times vão para o vestiário com {score} no placar."),
        t("intervalo_4", HALF_TIME, "Pausa para o intervalo com {score}."),
        t("intervalo_empate_1", HALF_TIME, "Intervalo com tudo igual: {score}.", HALF_TIME_DRAW),
        t("intervalo_empate_2", HALF_TIME, "Primeiro tempo termina empatado: {score}.", HALF_TIME_DRAW),
        t("intervalo_empate_3", HALF_TIME, "Ninguém saiu na frente até aqui: {score} no intervalo.", HALF_TIME_DRAW),
        t("intervalo_vantagem_1", HALF_TIME, "Intervalo com o {leader} na frente: {score}.", HALF_TIME_LEAD),
        t("intervalo_vantagem_2", HALF_TIME, "O {leader} vai para o vestiário vencendo: {score}.", HALF_TIME_LEAD),
        t("intervalo_vantagem_3", HALF_TIME, "Primeiro tempo do {leader} no placar: {score}.", HALF_TIME_LEAD),
        t("intervalo_vantagem_4", HALF_TIME, "Vantagem do {leader} ao fim do primeiro tempo: {score}.", HALF_TIME_LEAD),

        // ---- Fim de jogo -----------------------------------------------------
        t("fim_1", FULL_TIME, "Fim de jogo: {score}."),
        t("fim_2", FULL_TIME, "Apita o árbitro e termina a partida: {score}."),
        t("fim_vitoria_1", FULL_TIME, "Vitória do {winner}! Placar final: {score}.", FULL_TIME_WINNER),
        t("fim_vitoria_2", FULL_TIME, "O {winner} vence o {loser}: {score}.", FULL_TIME_WINNER),
        t("fim_vitoria_3", FULL_TIME, "Resultado definido a favor do {winner} no duelo com o {loser}. {score}.", FULL_TIME_WINNER),
        t("fim_vitoria_4", FULL_TIME, "Termina com triunfo do {winner} sobre o {loser}: {score}.", FULL_TIME_WINNER),
        t("fim_vitoria_5", FULL_TIME, "O {winner} fecha o jogo vencendo o {loser} por {score}.", FULL_TIME_WINNER),
        t("fim_vitoria_6", FULL_TIME, "Apito final e festa do {winner}: {score}.", FULL_TIME_WINNER),
        t("fim_vitoria_7", FULL_TIME, "Vitória confirmada do {winner} diante do {loser}. {score}.", FULL_TIME_WINNER),
        t("fim_empate_1", FULL_TIME, "Empate no apito final: {score}.", FULL_TIME_DRAW),
        t("fim_empate_2", FULL_TIME, "Ninguém venceu: {score} e um ponto para cada lado.", FULL_TIME_DRAW),
        t("fim_empate_3", FULL_TIME, "Tudo igual até o fim entre {club} e {opponent}: {score}.", FULL_TIME_DRAW),
        t("fim_empate_4", FULL_TIME, "O jogo termina empatado: {score}.", FULL_TIME_DRAW),
        t("fim_empate_5", FULL_TIME, "Igualdade no placar final: {score}.", FULL_TIME_DRAW),
        t("fim_empate_6", FULL_TIME, "Empate entre {club} e {opponent} no apito final: {score}.", FULL_TIME_DRAW),

        // ---- Disputa de pênaltis ---------------------------------------------
        t("penaltis_1", SHOOTOUT, "Nos pênaltis, {shootoutScore}. O {winner} vence a disputa!"),
        t("penaltis_2", SHOOTOUT, "Decisão por pênaltis: {shootoutScore}. Vitória do {winner}."),
        t("penaltis_3", SHOOTOUT, "A disputa de pênaltis termina com {shootoutScore} e festa do {winner}."),
        t("penaltis_4", SHOOTOUT, "Empate no tempo normal e decisão nas penalidades: {shootoutScore}."),
        t("penaltis_5", SHOOTOUT, "O {winner} leva a melhor nos pênaltis contra o {loser}: {shootoutScore}."),
        t("penaltis_6", SHOOTOUT, "Nas penalidades, melhor para o {winner}: {shootoutScore}."),
        t("penaltis_7", SHOOTOUT, "Disputa decidida: {shootoutScore}, com vitória do {winner}."),
    )

    fun templatesFor(kind: CommentaryKind): List<CommentaryTemplate> =
        templates.filter { it.kind == kind }

    /** Marcadores usados por um modelo, na ordem em que aparecem. */
    fun placeholdersOf(template: CommentaryTemplate): List<String> {
        val result = ArrayList<String>()
        var index = 0
        val pattern = template.pattern
        while (index < pattern.length) {
            val open = pattern.indexOf('{', index)
            if (open < 0) break
            val close = pattern.indexOf('}', open)
            if (close < 0) break
            result.add(pattern.substring(open + 1, close))
            index = close + 1
        }
        return result
    }
}
