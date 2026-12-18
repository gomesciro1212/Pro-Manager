# Pro Manager

Remaster horizontal do Pro Manager: reaproveita as mecânicas e os sistemas
bons do jogo atual, completa os incompletos, corrige os errados e introduz
novidades. É um app novo, instalado lado a lado com o atual, feito para uso
pessoal no Redmi 12 (Android 13). O jogo atual está descontinuado, mas
preservado como referência.

## O que o jogo é

Manager de futebol horizontal com 8 ligas jogáveis (Premier League,
Championship, La Liga, Bundesliga, Serie A, Ligue 1, Brasileirão e MLS no
novo formato), Estaduais, playoffs, presets táticos com impacto real na
partida, campo 2D, mercado e contratos com paridade entre jogador e CPU,
finanças em livro único, base/treino/scout com profundidade (overall exato,
potencial e atributos em estimativas refinadas por observação), diretoria e
presidente com entrevista, comissão técnica completa, mensagens geradas de
eventos reais, histórico de carreira e propostas/demissão com troca de clube.
Copas nacionais e continentais são trabalho futuro, fora da primeira entrega.

## Estado honesto

Fundação parcial e interna — **não é o jogo completo, não é beta e não está
pronto para playtest**.

- Núcleo determinístico em Kotlin puro (`core/`): calendário e progressão de
  temporada, motor de partida, pessoas/mercado/contratos/finanças,
  base/treino/scout, diretoria/comissão/mensagens/carreira, pacote de dados
  versionado com validador e editor. 152 arquivos Kotlin, 534 testes JUnit
  escritos.
- Base de dados v1 corrigida e balanceada: 170 clubes, 4.456 jogadores,
  Ligue 1 completa, teto de overall 92, exatamente 7 jogadores 90+,
  Messi 87/87.
- **Nada compilou nem rodou ainda**: não há Java na máquina de
  desenvolvimento; o CI deste repo é o primeiro compile e a primeira
  execução dos testes. Preflight até aqui foi estático.
- Scaffold do app Android, design system e version catalog
  (`gradle/libs.versions.toml`) ainda não existem neste repo; sem o catalog
  o módulo `:core` não configura. Assets reais (escudos/minifaces) ainda não
  foram transportados; cobertura só será afirmada após transporte auditado.

## Como buildar

Pré-requisitos: JDK 17 e o Gradle wrapper do repo (`./gradlew`), quando o
scaffold entrar. Hoje, sem wrapper e sem version catalog, **não há build
local nem no CI** — o workflow detecta a ausência e declara no resumo que
nada foi compilado, em vez de fingir verde.

Quando o catalog existir (etapa núcleo):

```bash
./gradlew :core:test
```

Quando o app existir (etapa app):

```bash
./gradlew testDebugUnitTest assembleDebug
```

O APK de debug do CI é artifact interno de prova de compilação, assinado com
chave debug do runner: **não é build para instalar**. APK instalável só sai
na entrega completa, assinado com a keystore única configurada via secrets
do GitHub (nunca versionada, nunca enviada em chat).

## Processo

- Trabalho via **branch + pull request**, com revisão antes de qualquer
  merge na `main`. A única exceção foi o commit inicial de bootstrap
  (este README e o `.gitignore`), porque um repo vazio não tem base para PR.
- O workflow de CI precisa existir na `main` e na branch de trabalho para
  rodar no PR.
- **Entrega única e completa, sem APK intermediário**: nada de Release ou
  build para testar no meio do caminho. Release de APK só manual, na entrega
  completa aprovada, com novo `versionCode` a cada correção — nunca
  sobrescrever uma Release existente.
- Qualidade sem data forçada. Sistema só é dado como pronto com teste
  executado no CI e, quando aplicável, playtest no aparelho.
