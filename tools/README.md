# tools/ — pipeline de dados do remaster

## auditar_base.py

Audita e converte a base hardcoded em Kotlin do **Pro Manager atual**
(nunca do Pro Soccer) para JSON, medindo sem inventar: campo ausente sai
ausente e é contado; balanceamento e Ligue 1 **não** são aplicados aqui
(ver `../dados/plano-correcao-balanceamento-ligue1.md`).

```bash
python3 auditar_base.py \
  --entrada ~/checkout-pro-manager-27 \
  --saida ../dados \
  --verificacao-remota ../dados/verificacao-remota.json
# medir o pacote do PR #7 separadamente (Estaduais, fora do main):
python3 auditar_base.py --entrada ... --saida /tmp/pr7 --incluir-pr7
```

Saídas: `base-convertida.json` (ligas/clubes/jogadores fiéis à fonte, com
`_fonte`/`_formato` por jogador), `relatorio-auditoria.json` e
`relatorio-auditoria-base.md` (números da execução).

Regras: ordem de `buildInitialPlayers()` com `distinctBy{id}` reportado;
arquivos do PR #7 (`EstaduaisData.kt`, `LeagueCalendarEngine.kt`) excluídos
por padrão e a contaminação da cópia local detectada/reportada; fonte
oficial é o repo remoto — a cópia local serve para desenvolver e conferir,
não como verdade final. Somente leitura na entrada; Python 3 stdlib.

## gerar_base_v1.py + pacote_dados.py + validar_pacote.py

`gerar_base_v1.py` produz `../dados/pacote-v1.json` (pacote versionado
schema 1 / conteúdo v1, checksum SHA-256 do JSON canônico sem o campo de
checksum), `../dados/base-v1-relatorio.md` e `../dados/base-v1-relatorio.json` e
`../dados/base-v1-diff.json` (toda mudança de overall/potential com regra).
Fontes: base convertida da auditoria, Ligue 1 montada para o Pro Soccer
somente como dados a verificar (nunca assets), tabelas de balanceamento
top-50/lote 2 e cores da Premier League casadas por id. Campo
materializado leva a regra em `provenance.derivedFields`.

`pacote_dados.py` é o validador compartilhado (constantes de calibração
nomeadas; o núcleo Kotlin espelha as mesmas regras) e
`validar_pacote.py` é a CLI: sai 1 listando toda violação.

```bash
python3 gerar_base_v1.py      # regenera pacote + relatórios (reprodutível)
python3 validar_pacote.py     # valida ../dados/pacote-v1.json
python3 test_pacote_dados.py  # testes executados sobre o pacote real
```
