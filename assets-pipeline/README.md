# assets-pipeline — transporte e gate de assets do remaster

Fonte única: **Pro Manager atual** (`gomesciro1212/Pro-Manager-27-`).
Nunca assets do Pro Soccer (minifaces de corpo inteiro lá; padrão aqui é
**só rosto/cabeça e ombros**). Sem teto de tamanho de APK. Todo asset
transportado é `rightsTier: personal-only` (foto/escudo de terceiro não
tem licença de publicação; build publicável filtra e usa fallback).

## Números de partida (não são cobertura confirmada)

Herdados do inventário verificado de 14 dez 2026
(`~/workspace/pro-soccer/INVENTARIO-BASE.md` §5), com reconferência parcial
somente-leitura em 17 dez 2026 (`../dados/verificacao-remota.json`):

- Minifaces: ≈1.189 no `main` (derivado; a listagem remota trunca em
  1.000 — reconfirmado ≥1.000, total exato **pendente**) + 488 do
  Brasileirão no PR #6 (13 jogadores sem retrato seguro). Premier League
  praticamente completa; Brasileirão majoritariamente sem no `main`.
- Escudos: 157 de clubes no `main` (reconfirmado pasta a pasta em
  17 dez: 20+19+24+21+30+20+23) + 27 dos Estaduais no PR #7 (só Cametá
  sem) + 9 de competições. Há escudos de clubes fora do jogo e nomes de
  arquivo ≠ `clubId` (ex.: `bayern.png`).
- Ligue 1: sem escudos e sem minifaces (liga incompleta).
- Registro manual atual (`CustomPlayerMinifacePack.kt`: 1.185 entradas,
  1.180 únicas, 3.199 aliases) e packs de logo em código são a causa de
  rosto errado/asset invisível: **descartados** no remaster. Resolução
  por ID exato a partir do manifesto gerado.

Cobertura real por liga/clube só existe depois do transporte auditado
abaixo. Nenhum número final é afirmado antes disso.

## Manifesto esperado (base v1, gerado e conferido)

`manifesto-esperado-v1.json` (gerador: `manifesto_esperado.py`, a partir de
`../dados/pacote-v1.json`): **170 escudos** de liga + **4.456 minifaces**,
cada um com ID exato, liga/clube, destino canônico
`assets/<tipo>/<id>.png`, prioridade de cobertura e fonte esperada.
Prioridade de miniface é proxy declarado (a base não traz titulares):
XI provável 4-3-3 por posição/overall = tier 1 (1.870), grupo de jogo
de 18 = tier 2 (1.190), resto do elenco = tier 3 (1.293), agentes
livres por overall = tier 4 (103). Escudo de liga é tier 1 ordenado por
reputação. Os **28 clubes só de Estadual ainda não têm ID declarado**
localmente: entram com `--estaduais estaduais.json`
(`[{id, nome, estadual}]` extraído da fonte do PR #7) como tier 2 —
ID nunca é inventado. Sem fonte declarada hoje: Ligue 1 inteira
(18 escudos, 450 minifaces). Cobertura real: **desconhecida** até o
transporte auditado; gate contra árvore vazia confirma 0/170 e 0/4.456.

## Passo a passo exato do transporte (quando houver checkout completo)

1. Checkout limpo e somente-leitura do Pro Manager atual, três fontes
   separadas, anotando o commit de cada uma: `main`, branch do PR #6
   (`minifaces-brasileirao`) e branch do PR #7
   (`calendario-brasileirao-estaduais`). Nunca o Pro Soccer — o
   transporte recusa caminho/rótulo dele.
2. Regerar/conferir o manifesto esperado sobre o pacote vigente e, com
   os IDs dos 28 clubes de Estadual extraídos da fonte do PR #7,
   incluí-los via `--estaduais`. Divergência de contagem/checksum para
   e revisa antes de transportar.
3. Transportar em execuções separadas por fonte declarada (miniface só
   por ID exato; `--mapa` é proibido para miniface):

   ```bash
   python3 transportar_assets.py --fonte <checkout-main>/app/src/main/assets/minifaces \
     --destino ./assets-transportados --tipo minifaces \
     --manifesto-esperado manifesto-esperado-v1.json \
     --fonte-declarada main --rotulo-fonte "Pro-Manager-27- main <commit>"
   python3 transportar_assets.py --fonte <checkout-pr6>/app/src/main/assets/minifaces \
     --destino ./assets-transportados --tipo minifaces \
     --manifesto-esperado manifesto-esperado-v1.json \
     --fonte-declarada pr6 --rotulo-fonte "Pro-Manager-27- PR #6 <commit>"
   ```

   Divergência entre fontes é recusada e revisada, nunca sobrescrita no
   automático. Cada execução reporta órfãos da fonte e faltantes
   priorizados após aquela fonte.
4. Escudos do `main` com mapa stem→clubId conferido à mão
   (`--mapa mapa-escudos.json --mapa-revisado`; sem a declaração o
   transporte recusa) e escudos de Estadual do PR #7 em execução
   separada (`--fonte-declarada pr7`). Órfão na fonte (clube fora do
   jogo) é reportado e ignorado, nunca adivinhado.
5. Rodar o gate e tratar a quarentena com revisão visual (recorte com
   verificação ou rejeição + fallback; nunca aceite automático):

   ```bash
   python3 gate_assets.py --raiz ./assets-transportados \
     --manifesto-esperado manifesto-esperado-v1.json --relatorio gate.json
   ```

   O relatório traz cobertura por liga e por clube, faltantes
   priorizados, órfãos e quarentena com liga/clube. Calibrar os
   limiares de rosto com a amostra real e registrar a calibração.
6. Commitar árvore + `manifesto.json` final (hash, origem, fonte
   declarada e `rightsTier: personal-only` por asset) no mesmo commit
   no repo novo; o app resolve `<id>.png` por ID exato. Quem faltar usa
   fallback procedural premium; nunca rosto de outro.

## Lacunas de fonte conhecidas (sem promessa de cobertura)

- **Ligue 1**: 18 escudos e 450 minifaces sem fonte declarada no jogo
  atual — fallback até existir fonte verificada.
- **Cametá**: único dos 28 de Estadual sem escudo no PR #7 (27/28).
- **Brasileirão**: 13 jogadores sem retrato seguro mesmo com o PR #6.
- Total exato de minifaces do `main` não confirmado (listagem remota
  truncou em 1.000; ≈1.189 é herdado, não medido).

## O que o gate verifica

Órfãos, faltantes (reportados; cobertura parcial é válida com fallback),
duplicados por SHA-256, nome fora de `<id>.png`, PNG inválido (assinatura,
CRC, IHDR), dimensões/transparência (parse IHDR/tRNS + decode IDAT só com
stdlib — `pngutil.py`), manifesto presente e hash/rightsTier conferindo
arquivo a arquivo, e heurística de enquadramento de rosto: figura estreita
ocupando a altura toda até a base, metade inferior esparsa com base
estreita (pernas), massa concentrada embaixo ou fundo sem transparência
→ **quarentena para revisão visual**. Passar na heurística não é aceite
final de enquadramento nem de identidade (identidade: nome+clube+idade na
fonte; amostra visual obrigatória). Limiares são iniciais e devem ser
calibrados com amostra real transportada, registrando a calibração.

## Teste

```bash
python3 test_gate.py   # fixtures sintéticas mínimas, sem asset real
```

Resultado em 17 dez 2026: 13/13; em 18 dez 2026, com manifesto
esperado/fontes declaradas/cobertura por liga-clube: **22/22 OK**
(inclui recusa de fonte Pro Soccer, de mapa/alias em miniface e de mapa
de escudo sem declaração de revisão). Gate contra o manifesto real sem
transporte: 0/170 escudos e 0/4.456 minifaces, faltante prioritário
número 1 = Haaland — esperado antes do transporte. O relatório antigo
`relatorio-gate-sem-transporte.json` é da base anterior (0/4.012,
0/153) e ficou como histórico.
