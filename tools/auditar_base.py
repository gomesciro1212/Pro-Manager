#!/usr/bin/env python3
"""Auditoria + conversão da base do Pro Manager ATUAL para o remaster.

Somente leitura na fonte; Python 3 stdlib apenas. Não inventa valor algum:
campo ausente na fonte sai ausente e é contado. Não aplica balanceamento,
não completa Ligue 1, não remove duplicado semântico (Kanu): só mede e
reporta, para a correção ser uma passada decidida e registrada (ver
dados/plano-correcao-balanceamento-ligue1.md).

Fonte oficial = repo remoto gomesciro1212/Pro-Manager-27- (main). A cópia
local conhecida (github-upload/clean) está contaminada pelo staging do
PR #7: EstaduaisData.kt e LeagueCalendarEngine.kt não existem no main e o
DefaultDatabase.kt local chama EstaduaisData. Por isso este script EXCLUI
os arquivos do PR #7 por padrão e detecta/reporta a contaminação; use
--incluir-pr7 apenas para medir o pacote do PR #7 separadamente.

Formatos de escrita na fonte (inventário verificado):
  Player(id = "...", ...) / tp(id = "...", ...)  argumentos nomeados
  p("id","nome","curto",idade,"nac","flag",clubeVar,POS,ovr[, potential=..])
Ordem de montagem replicada de DefaultDatabase.buildInitialPlayers()
(distinctBy{id}: primeira ocorrência vence; descartados são reportados).

Uso:
  python3 auditar_base.py --entrada ~/checkout-pro-manager-27 \
      --saida ../dados [--verificacao-remota ../dados/verificacao-remota.json]
Saídas em --saida: base-convertida.json, relatorio-auditoria.json,
relatorio-auditoria-base.md (números da execução, não digitados à mão).
"""
import argparse, hashlib, json, re, sys, unicodedata
from collections import Counter, defaultdict
from datetime import date
from pathlib import Path

SCHEMA = "pro-manager-remaster/base-auditada-v1"
# Ordem real de buildInitialPlayers() (lida na cópia local, 17 dez 2026);
# arquivos Transfermarkt entram dentro do addPlayers do arquivo-mãe.
ORDEM = ["DefaultDatabase.kt",
         "FreeAgentsLot1Data.kt", "FreeAgentsLot2Data.kt", "FreeAgentsLot3Data.kt",
         "FreeAgentsLot4Data.kt", "FreeAgentsPart2Data.kt",
         "SerieAPlayersData.kt", "SerieATransfermarktData.kt",
         "MLSPlayersData.kt", "MLSTransfermarktPart1Data.kt",
         "MLSTransfermarktPart2Data.kt", "MLSTransfermarktPart3Data.kt",
         "OsasunaPlayersData.kt", "EspanyolPlayersData.kt",
         "PremierLeagueAdditionsData.kt", "PremierLeagueTransfermarktPart1Data.kt",
         "PremierLeagueTransfermarktPart2Data.kt",
         "ChampionshipPlayersPart1Data.kt", "ChampionshipPlayersPart2Data.kt",
         "ChampionshipPlayersPart3Data.kt", "ChampionshipPlayersPart4Data.kt",
         "ChampionshipTransfermarktPart1Data.kt", "ChampionshipTransfermarktPart2Data.kt",
         "BundesligaTransfermarktData.kt",
         "BrasileiraoAdditionsData.kt", "BrasileiraoTransfermarktData.kt",
         "LaLigaTransfermarktData.kt"]
ARQUIVOS_CLUBES = ["DefaultDatabase.kt", "MLSClubsData.kt",
                   "ChampionshipClubsData.kt", "SerieAClubsData.kt"]
PR7 = ["EstaduaisData.kt", "LeagueCalendarEngine.kt"]
POSICOES = {"GK", "CB", "LB", "RB", "CDM", "CM", "CAM", "LM", "RM", "LW", "RW", "ST", "CF"}
CAMPOS_JOGADOR = ["potential", "marketValueEur", "weeklyWageEur", "heightCm",
                  "weightKg", "contractYearsRemaining", "preferredFoot",
                  "secondaryPositions", "technical", "physical", "mental",
                  "goalkeeping"]
# Calibração conservadora aprovada (documento-mestre §6)
TETO_OVERALL, MAX_90MAIS = 92, 7


def chamadas(texto, nome):
    """(pos, corpo) de cada `nome(` com parênteses balanceados, respeitando strings."""
    for m in re.finditer(r"(?<![\w.])" + nome + r"\s*\(", texto):
        i, prof, em_str, esc = m.end(), 1, False, False
        while i < len(texto) and prof:
            c = texto[i]
            if em_str:
                esc = (c == "\\") if not esc else False
                if c == '"' and not esc:
                    em_str = False
            elif c == '"':
                em_str = True
            elif c == "(":
                prof += 1
            elif c == ")":
                prof -= 1
            i += 1
        yield m.start(), texto[m.end():i - 1]


def dividir(corpo):
    args, atual, prof, em_str, esc = [], [], 0, False, False
    for c in corpo:
        if em_str:
            atual.append(c)
            if esc:
                esc = False
            elif c == "\\":
                esc = True
            elif c == '"':
                em_str = False
            continue
        if c == '"':
            em_str = True
        elif c in "([{":
            prof += 1
        elif c in ")]}":
            prof -= 1
        if c == "," and prof == 0:
            args.append("".join(atual).strip()); atual = []
        else:
            atual.append(c)
    if "".join(atual).strip():
        args.append("".join(atual).strip())
    return args


def valor(bruto):
    b = bruto.strip()
    if re.fullmatch(r'"(?:[^"\\]|\\.)*"', b):
        return json.loads(b)
    if re.fullmatch(r"-?\d[\d_]*L?", b):
        return int(b.rstrip("L").replace("_", ""))
    if re.fullmatch(r"-?\d[\d_]*\.\d+", b):
        return float(b.replace("_", ""))
    if re.fullmatch(r"0x[0-9A-Fa-f_]+", b):
        return int(b.replace("_", ""), 16)
    if b in ("true", "false"):
        return b == "true"
    if b == "null":
        return None
    m = re.fullmatch(r"(?:PositionType\.|PreferredFoot\.)?([A-Z][A-Z_]*)", b)
    if m:
        return m.group(1)
    m = re.fullmatch(r"(Technical|Physical|Mental|Goalkeeping)Attributes\((.*)\)", b, re.S)
    if m:
        return {k.strip(): valor(v) for a in dividir(m.group(2)) if "=" in a
                for k, v in [a.split("=", 1)]}
    if b.startswith("listOf(") and b.endswith(")"):
        inner = b[7:-1].strip()
        return [valor(a) for a in dividir(inner)] if inner else []
    if b == "emptyList()":
        return []
    return {"expr": b}  # expressão não literal: preservada e contável, nunca resolvida no chute


def nomeados(corpo):
    out = {}
    for a in dividir(corpo):
        m = re.match(r"(\w+)\s*=(?!=)\s*(.+)$", a, re.S)
        if m:
            out[m.group(1)] = valor(m.group(2))
    return out


def norm(s):
    if not isinstance(s, str):
        return ""
    return re.sub(r"[^a-z0-9]+", " ",
                  unicodedata.normalize("NFKD", s).encode("ascii", "ignore")
                  .decode().lower()).strip()


def extrair_jogadores(texto, arquivo):
    vars_clube = dict(re.findall(r'val\s+(\w+)\s*=\s*"([^"]+)"', texto))
    achados = []
    for formato in ("Player", "tp"):
        for pos, corpo in chamadas(texto, formato):
            d = nomeados(corpo)
            if isinstance(d.get("id"), str):
                if "primaryPosition" not in d and "position" in d:
                    d["primaryPosition"] = d.pop("position")
                d["_fonte"], d["_formato"], d["_pos"] = arquivo, formato, pos
                achados.append(d)
    for pos, corpo in chamadas(texto, "p"):
        args = dividir(corpo)
        if len(args) < 9 or not args[0].startswith('"'):
            continue
        d = {"id": valor(args[0]), "name": valor(args[1]), "shortName": valor(args[2]),
             "age": valor(args[3]), "nationality": valor(args[4]),
             "nationalityFlag": valor(args[5]),
             "clubId": valor(args[6]) if args[6].startswith('"')
                       else vars_clube.get(args[6].strip()),
             "primaryPosition": valor(args[7]), "overall": valor(args[8]),
             "_fonte": arquivo, "_formato": "p", "_pos": pos}
        for x in args[9:]:
            m = re.match(r"(\w+)\s*=(?!=)\s*(.+)$", x, re.S)
            if m:
                d[m.group(1)] = valor(m.group(2))
        achados.append(d)
    return sorted(achados, key=lambda d: d.pop("_pos"))


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--entrada", required=True,
                    help="raiz do checkout do Pro Manager atual ou pasta .../data")
    ap.add_argument("--saida", required=True)
    ap.add_argument("--incluir-pr7", action="store_true",
                    help="mede também EstaduaisData.kt (PR #7, fora do main)")
    ap.add_argument("--verificacao-remota",
                    help="JSON com contagens lidas no repo remoto (somente leitura)")
    a = ap.parse_args()
    entrada = Path(a.entrada).expanduser()
    if (entrada / "app/src/main/java/com/example/data").is_dir():
        raiz, dados_dir = entrada, entrada / "app/src/main/java/com/example/data"
    else:
        raiz, dados_dir = entrada, entrada
    if not (dados_dir / "DefaultDatabase.kt").exists():
        sys.exit(f"DefaultDatabase.kt não encontrado em {dados_dir}")

    # --- contaminação / procedência da fonte local ---
    arquivos = {p.name: p for p in dados_dir.glob("*.kt")}
    texto_dd = arquivos["DefaultDatabase.kt"].read_text(encoding="utf-8")
    contaminacao = {
        "arquivosPR7Presentes": [n for n in PR7 if n in arquivos],
        "defaultDatabaseChamaEstaduais": "EstaduaisData" in texto_dd,
        "pngsNaArvoreLocal": sum(1 for _ in raiz.rglob("*.png")) if raiz != dados_dir else None,
        "hashesArquivosDados": {n: hashlib.sha256(p.read_bytes()).hexdigest()[:16]
                                for n, p in sorted(arquivos.items())},
    }

    ordem = ORDEM + (["EstaduaisData.kt"] if a.incluir_pr7 else [])
    jogadores, descartados, por_arquivo, por_formato = [], [], {}, Counter()
    vistos = {}
    for nome in ordem:
        if nome not in arquivos:
            por_arquivo[nome] = "AUSENTE"; continue
        achados = extrair_jogadores(arquivos[nome].read_text(encoding="utf-8"), nome)
        por_arquivo[nome] = len(achados)
        for d in achados:
            por_formato[d["_formato"]] += 1
            if d["id"] in vistos:
                descartados.append({"id": d["id"], "mantidoDe": vistos[d["id"]],
                                    "descartadoDe": nome, "name": d.get("name")})
            else:
                vistos[d["id"]] = nome; jogadores.append(d)

    clubes, ligas = [], []
    for nome in ARQUIVOS_CLUBES + (["EstaduaisData.kt"] if a.incluir_pr7 else []):
        if nome not in arquivos:
            continue
        for _, corpo in chamadas(arquivos[nome].read_text(encoding="utf-8"), "Club"):
            d = nomeados(corpo)
            if isinstance(d.get("id"), str):
                d["_fonte"] = nome; clubes.append(d)
    for _, corpo in chamadas(texto_dd, "League"):
        d = nomeados(corpo)
        if isinstance(d.get("id"), str):
            ligas.append(d)
    clubes_distintos = {c["id"]: c for c in clubes}
    clubes = list(clubes_distintos.values())

    club_ids = set(clubes_distintos)
    clube_liga = {c["id"]: c.get("leagueId") for c in clubes}
    clube_nome = {c["id"]: c.get("name") for c in clubes}
    por_clube = Counter(j.get("clubId") for j in jogadores)
    por_liga_j = Counter(clube_liga.get(j.get("clubId"), "sem_clube") for j in jogadores)
    por_liga_c = Counter(c.get("leagueId") for c in clubes)
    dist_elenco = Counter(por_clube.get(c, 0) for c in club_ids)

    def grupo(chave):
        g = defaultdict(list)
        for j in jogadores:
            g[chave(j)].append(j["id"])
        return {str(k): v for k, v in g.items() if len(v) > 1 and k[0]}

    suspeitos = grupo(lambda j: (norm(j.get("shortName")), j.get("clubId"), j.get("age")))
    mesmo_nome = grupo(lambda j: (norm(j.get("name")), j.get("clubId")))
    kanu = [{k: j.get(k) for k in ("id", "name", "shortName", "age", "clubId",
                                   "primaryPosition", "overall", "potential",
                                   "_fonte", "_formato")}
            for j in jogadores if "kanu" in norm(j.get("name")) or "kanu" in j["id"]]

    ausentes = {c: sum(1 for j in jogadores if c not in j) for c in CAMPOS_JOGADOR}
    ausentes_por_formato = {f: {c: sum(1 for j in jogadores
                                       if j["_formato"] == f and c not in j)
                                for c in CAMPOS_JOGADOR}
                            for f in sorted(por_formato)}
    gks = [j for j in jogadores if j.get("primaryPosition") == "GK"]
    ovr = [j["overall"] for j in jogadores if isinstance(j.get("overall"), int)]
    pot = [j["potential"] for j in jogadores if isinstance(j.get("potential"), int)]
    top = sorted((j for j in jogadores if isinstance(j.get("overall"), int)),
                 key=lambda j: (-j["overall"], j["id"]))
    messi = [{k: j.get(k) for k in ("id", "name", "clubId", "overall", "potential")}
             for j in jogadores if norm(j.get("name")) == "lionel messi"]
    ligue1_clubes = [c for c in clubes if c.get("leagueId") == "ligue_1"]
    exprs = Counter()
    for j in jogadores:
        for k, v in j.items():
            if isinstance(v, dict) and "expr" in v:
                exprs[k] += 1

    rel = {
        "schema": SCHEMA, "dataExecucao": date.today().isoformat(),
        "entrada": str(entrada), "incluiuPR7": a.incluir_pr7,
        "contaminacaoFonteLocal": contaminacao,
        "jogadoresBrutos": sum(v for v in por_arquivo.values() if isinstance(v, int)),
        "jogadoresAposDistinctBy": len(jogadores),
        "idsDuplicadosDescartados": descartados,
        "clubes": len(clubes), "ligas": len(ligas),
        "clubesPorLiga": dict(sorted(por_liga_c.items(), key=lambda x: str(x[0]))),
        "jogadoresPorLiga": dict(sorted(por_liga_j.items(), key=lambda x: str(x[0]))),
        "jogadoresPorArquivo": por_arquivo, "jogadoresPorFormato": dict(por_formato),
        "distribuicaoTamanhosElenco": {str(k): v for k, v in sorted(dist_elenco.items())},
        "elencosForaDe25a27": [{"clubId": c, "clube": clube_nome.get(c),
                                "liga": clube_liga.get(c), "jogadores": n}
                               for c, n in sorted(por_clube.items(), key=lambda x: (x[1], str(x[0])))
                               if c in club_ids and not 25 <= n <= 27],
        "clubesSemJogador": sorted(c for c in club_ids if por_clube.get(c, 0) == 0),
        "jogadoresSemClubeValido": {str(c): n for c, n in por_clube.items()
                                    if c not in club_ids},
        "clubesComLigaInvalida": [c["id"] for c in clubes
                                  if c.get("leagueId") not in {l["id"] for l in ligas}],
        "suspeitosDuplicadosShortNameClubeIdade": suspeitos,
        "mesmoNomeNormalizadoMesmoClube": mesmo_nome,
        "kanu": kanu,
        "camposAusentes": ausentes, "camposAusentesPorFormato": ausentes_por_formato,
        "valoresExpressaoNaoLiteral": dict(exprs),
        "goleiros": {"total": len(gks),
                     "comGoalkeepingExplicito": sum(1 for j in gks if "goalkeeping" in j),
                     "naoGoleirosComGoalkeeping": sum(
                         1 for j in jogadores
                         if j.get("primaryPosition") != "GK" and "goalkeeping" in j)},
        "overall": {"min": min(ovr), "max": max(ovr), "acimaDoTeto92":
                    [{"id": j["id"], "overall": j["overall"]} for j in top
                     if j["overall"] > TETO_OVERALL],
                    "quantidade90Mais": sum(1 for v in ovr if v >= 90),
                    "lista90Mais": [{"id": j["id"], "name": j.get("name"),
                                     "overall": j["overall"],
                                     "potential": j.get("potential")}
                                    for j in top if j["overall"] >= 90]},
        "potential": {"presentes": len(pot), "ausentes": len(jogadores) - len(pot),
                      "min": min(pot) if pot else None, "max": max(pot) if pot else None,
                      "quantidade88Mais": sum(1 for v in pot if v >= 88),
                      "quantidade90Mais": sum(1 for v in pot if v >= 90),
                      "lista90Mais": [{"id": j["id"], "name": j.get("name"),
                                       "overall": j.get("overall"),
                                       "potential": j["potential"]}
                                      for j in sorted(jogadores,
                                                      key=lambda j: -j.get("potential", 0))
                                      if isinstance(j.get("potential"), int)
                                      and j["potential"] >= 90],
                      "menorQueOverall": sum(1 for j in jogadores
                                             if isinstance(j.get("potential"), int)
                                             and isinstance(j.get("overall"), int)
                                             and j["potential"] < j["overall"])},
        "messi": messi,
        "idades": {"min": min(j["age"] for j in jogadores if isinstance(j.get("age"), int)),
                   "max": max(j["age"] for j in jogadores if isinstance(j.get("age"), int))},
        "posicoes": dict(Counter(j.get("primaryPosition") for j in jogadores)),
        "posicoesInvalidas": sorted({str(j.get("primaryPosition")) for j in jogadores
                                     if j.get("primaryPosition") not in POSICOES}),
        "mercado": {"valorZero": [j["id"] for j in jogadores
                                  if j.get("marketValueEur") == 0],
                    "valorMaximoEur": max((j["marketValueEur"] for j in jogadores
                                           if isinstance(j.get("marketValueEur"), int)),
                                          default=None)},
        "ligue1": {"ligaDeclarada": any(l["id"] == "ligue_1" for l in ligas),
                   "clubes": [{"id": c["id"], "name": c.get("name"),
                               "jogadores": por_clube.get(c["id"], 0)}
                              for c in ligue1_clubes],
                   "jogadores": por_liga_j.get("ligue_1", 0)},
        "camposClubeAusentes": {c: sum(1 for x in clubes if c not in x) for c in
                                ("secondaryColorHex", "stadiumName", "stadiumCapacity",
                                 "foundedYear", "conference", "sponsorName")},
    }
    if a.verificacao_remota:
        rel["verificacaoRemota"] = json.loads(
            Path(a.verificacao_remota).expanduser().read_text(encoding="utf-8"))

    saida = Path(a.saida).expanduser(); saida.mkdir(parents=True, exist_ok=True)
    (saida / "base-convertida.json").write_text(json.dumps(
        {"schema": SCHEMA, "dataExecucao": rel["dataExecucao"],
         "aviso": "Conversão fiel da fonte local auditada; campos ausentes NÃO "
                  "foram inventados; balanceamento/Ligue 1 ainda não aplicados.",
         "ligas": ligas, "clubes": clubes, "jogadores": jogadores},
        ensure_ascii=False, indent=1), encoding="utf-8")
    (saida / "relatorio-auditoria.json").write_text(
        json.dumps(rel, ensure_ascii=False, indent=1), encoding="utf-8")
    (saida / "relatorio-auditoria-base.md").write_text(gerar_md(rel), encoding="utf-8")
    print(json.dumps({k: rel[k] for k in ("jogadoresBrutos", "jogadoresAposDistinctBy",
                     "clubes", "ligas", "clubesPorLiga", "jogadoresPorLiga")},
                     ensure_ascii=False, indent=1))
    print(f"relatório em {saida / 'relatorio-auditoria-base.md'}")


def gerar_md(r):
    L = []
    w = L.append
    w("# Auditoria da base atual — Pro Manager (remaster)\n")
    w(f"Execução: {r['dataExecucao']} · entrada local: `{r['entrada']}` · "
      f"incluiu PR #7: {'sim' if r['incluiuPR7'] else 'não'} · "
      "script: `tools/auditar_base.py` (stdlib). Todos os números abaixo "
      "saíram desta execução, salvo as seções marcadas como herdadas/remotas.\n")
    w("## 1. Procedência — o que é verificado, herdado e pendente\n")
    c = r["contaminacaoFonteLocal"]
    w("**Verificado localmente nesta execução:** contagens e campos extraídos "
      "dos `.kt` da cópia local, excluídos os arquivos do PR #7.")
    w(f"- Arquivos do PR #7 presentes na cópia local: "
      f"{', '.join(c['arquivosPR7Presentes']) or 'nenhum'} "
      "(não existem no `main`; staging contaminado).")
    w(f"- `DefaultDatabase.kt` local chama `EstaduaisData`: "
      f"{'sim' if c['defaultDatabaseChamaEstaduais'] else 'não'} "
      "(no `main` essa chamada não existe — divergência conhecida da cópia).")
    w(f"- PNGs na árvore local: {c['pngsNaArvoreLocal']} "
      "(assets não estão na cópia local; cobertura real só no remoto/checkout).")
    w("\n**Herdado do inventário** (`~/workspace/pro-soccer/INVENTARIO-BASE.md`, "
      "14 dez 2026, conferido então contra o remoto): arquivos de `data/` da "
      "cópia local com tamanho byte a byte igual ao `main`, exceto os citados "
      "acima; minifaces ≈1.189 no main (derivadas, listagem truncava em 1.000) "
      "+ 488 do PR #6; escudos 157 + 27 dos Estaduais (Cametá sem); Ligue 1 "
      "sem escudos/minifaces. Estes números NÃO foram remedidos arquivo a "
      "arquivo nesta execução.")
    if "verificacaoRemota" in r:
        w("\n**Verificado no remoto (somente leitura, nesta rodada):**")
        for linha in r["verificacaoRemota"].get("linhas", []):
            w(f"- {linha}")
    w("\n**Pendente:** fonte oficial é o repo remoto; rodar este mesmo script "
      "sobre checkout limpo do `main` (e, separadamente, dos branches dos "
      "PRs #6/#7) e confirmar que os números reproduzem. Cobertura de "
      "minifaces por liga/clube e enquadramento de rosto só após o transporte "
      "auditado (assets-pipeline). Nenhum número de cobertura final é "
      "afirmado aqui.\n")
    w("## 2. Contagens (execução local)\n")
    w(f"- Jogadores brutos: **{r['jogadoresBrutos']}** · após `distinctBy{{id}}`: "
      f"**{r['jogadoresAposDistinctBy']}** · IDs duplicados descartados: "
      f"**{len(r['idsDuplicadosDescartados'])}**")
    w(f"- Clubes: **{r['clubes']}** · ligas declaradas: **{r['ligas']}** · "
      f"formatos de escrita: {r['jogadoresPorFormato']}")
    w("\n| Liga | Clubes | Jogadores |\n|---|---:|---:|")
    for liga in sorted(set(r["clubesPorLiga"]) | set(r["jogadoresPorLiga"])):
        w(f"| {liga} | {r['clubesPorLiga'].get(liga, 0)} | "
          f"{r['jogadoresPorLiga'].get(liga, 0)} |")
    w(f"\nDistribuição de tamanho de elenco: {r['distribuicaoTamanhosElenco']}")
    w(f"\n### Elencos fora de 25–27 ({len(r['elencosForaDe25a27'])})\n")
    w("| Clube | Liga | Jogadores |\n|---|---|---:|")
    for e in r["elencosForaDe25a27"]:
        w(f"| {e['clube']} (`{e['clubId']}`) | {e['liga']} | {e['jogadores']} |")
    w(f"\nJogadores sem clube válido: {r['jogadoresSemClubeValido']} · "
      f"clubes com liga inválida: {r['clubesComLigaInvalida']} · "
      f"clubes sem jogador: {r['clubesSemJogador']}")
    w("\n## 3. Duplicados\n")
    w(f"- IDs duplicados: **{len(r['idsDuplicadosDescartados'])}** "
      f"{r['idsDuplicadosDescartados']}")
    w(f"- Mesmo shortName normalizado+clube+idade: "
      f"{r['suspeitosDuplicadosShortNameClubeIdade']}")
    w(f"- Mesmo nome normalizado+clube: {r['mesmoNomeNormalizadoMesmoClube']}")
    w("- Registros com 'Kanu' (duplicidade semântica conhecida no Bahia):")
    for k in r["kanu"]:
        w(f"  - `{k['id']}` {k['name']} · {k['age']} anos · {k['clubId']} · "
          f"{k['primaryPosition']} · OVR {k['overall']} · POT {k['potential']} · "
          f"fonte {k['_fonte']} ({k['_formato']})")
    w("\n## 4. Campos derivados/ausentes (não inventados)\n")
    w("| Campo | Ausentes | de |\n|---|---:|---:|")
    for campo, n in r["camposAusentes"].items():
        w(f"| {campo} | {n} | {r['jogadoresAposDistinctBy']} |")
    w(f"\nPor formato: `{json.dumps(r['camposAusentesPorFormato'], ensure_ascii=False)}`")
    w(f"\nValores como expressão não literal (preservados, não resolvidos): "
      f"{r['valoresExpressaoNaoLiteral']}")
    g = r["goleiros"]
    w(f"\nGoleiros: {g['total']} · com `goalkeeping` explícito: "
      f"{g['comGoalkeepingExplicito']} · não-goleiros com `goalkeeping`: "
      f"{g['naoGoleirosComGoalkeeping']} (restante é derivado em runtime no "
      "jogo atual; no remaster, materializar com regra nomeada e testada).")
    w(f"\nCampos de clube ausentes: {r['camposClubeAusentes']}")
    w("\n## 5. Calibração conservadora x base atual\n")
    o, p = r["overall"], r["potential"]
    w(f"- Overall: {o['min']}–{o['max']} · acima do teto 92: "
      f"{len(o['acimaDoTeto92'])} {o['acimaDoTeto92']}")
    w(f"- Jogadores 90+: **{o['quantidade90Mais']}** (meta: só {MAX_90MAIS}) — "
      + ", ".join(f"{j['name']} {j['overall']}/{j['potential']}"
                  for j in o["lista90Mais"]))
    w(f"- Messi atual: {r['messi']} (meta aprovada: 87/87 — ainda não aplicado)")
    w(f"- Potential: presentes {p['presentes']}, ausentes {p['ausentes']}, "
      f"faixa {p['min']}–{p['max']} · 88+: **{p['quantidade88Mais']}** · "
      f"90+: **{p['quantidade90Mais']}** (meta: 88+ raro, 90+ quase nunca) · "
      f"potential < overall: {p['menorQueOverall']}")
    w("- Potentials 90+: " + ", ".join(
        f"{j['name']} {j['overall']}/{j['potential']}" for j in p["lista90Mais"]))
    w(f"- Idades: {r['idades']['min']}–{r['idades']['max']} · posições: "
      f"{r['posicoes']} · inválidas: {r['posicoesInvalidas']}")
    w(f"- Valor de mercado zero: {r['mercado']['valorZero']} · máximo: "
      f"€{r['mercado']['valorMaximoEur']}")
    w("\n## 6. Ligue 1 (casca)\n")
    l1 = r["ligue1"]
    w(f"- Liga declarada: {l1['ligaDeclarada']} · clubes: {l1['clubes']} · "
      f"jogadores: {l1['jogadores']}. Completar é trabalho de dados novos "
      "com fonte verificada (plano separado); nada foi inventado aqui.")
    w("\n## 7. Arquivos-fonte contados\n")
    for nome, n in r["jogadoresPorArquivo"].items():
        w(f"- `{nome}`: {n}")
    w("\nHashes (16 hex) dos `.kt` de dados lidos: "
      f"`{json.dumps(c['hashesArquivosDados'])}`")
    return "\n".join(L) + "\n"


if __name__ == "__main__":
    main()
