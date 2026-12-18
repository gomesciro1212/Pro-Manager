#!/usr/bin/env python3
"""Gera a base v1 corrigida e balanceada do novo Pro Manager.

Fontes (somente leitura, nenhuma modificada):
- dados/base-convertida.json (auditoria da base atual; cópia local com
  staging do PR #7 excluído — fonte oficial continua sendo checkout limpo
  do remoto, ver relatório);
- Ligue 1 completa montada para o Pro Soccer
  (~/workspace/pro-soccer/repo/app/src/main/assets/base/base-v1.json),
  usada SOMENTE como fonte de dados a verificar contra a calibração,
  nunca assets de lá;
- tabelas de balanceamento top-50 e lote 2 e cores da Premier League em
  ~/workspace/pro-manager-27/*.md, casadas por id.

Nenhum jogador ou número sem regra registrada: campo materializado leva
a regra em provenance.derivedFields; toda mudança de overall/potential
entra no diff auditável com regra. Elencos não são atualizados para
depois da janela de janeiro; composição ficcional 2026/27 mantida.
Só biblioteca padrão; reprodutível.
"""
import collections
import hashlib
import json
import math
import re
import statistics
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pacote_dados as pd

RAIZ = Path(__file__).resolve().parent.parent
CASA = Path.home()
TEMPORADA = "2026/27"
ANO_INICIAL = 2026  # contrato: untilSeasonYear = ANO_INICIAL + anos restantes

POS_MAP = {"CDM": "DM", "CAM": "AM"}
PAIS_CODIGO = {"premier_league": "ENG", "championship": "ENG",
               "la_liga": "ESP", "brasileirao": "BRA", "bundesliga": "GER",
               "serie_a": "ITA", "ligue_1": "FRA", "mls": "USA"}
ATTR13 = ["finishing", "passing", "dribbling", "tackling", "crossing",
          "pace", "stamina", "strength", "agility", "vision",
          "positioning", "composure", "aggression"]
SIGLAS = {"FIN": "finishing", "PAS": "passing", "DRI": "dribbling",
          "DES": "tackling", "CRU": "crossing", "RIT": "pace",
          "RES": "stamina", "FOR": "strength", "AGI": "agility",
          "VIS": "vision", "POS": "positioning", "COM": "composure",
          "AGR": "aggression", "REF": "reflexes", "SEG": "handling",
          "MER": "diving", "CHU": "kicking"}
PERFIL_POSICAO = {
    "GK": [-62, -18, -45, -58, -60, -25, -18, -2, -12, -25, -2, -4, -15],
    "CB": [-38, -8, -18, 6, -28, -12, 2, 8, -14, -16, 6, 4, 8],
    "LB": [-32, -4, -10, 2, 6, 8, 6, -4, 2, -10, 0, 0, 4],
    "RB": [-32, -4, -10, 2, 6, 8, 6, -4, 2, -10, 0, 0, 4],
    "DM": [-22, 4, -8, 6, -14, -10, 6, 6, -8, 2, 4, 2, 8],
    "CM": [-12, 6, 0, -2, 2, -6, 6, 0, 0, 6, 2, 2, 2],
    "AM": [-4, 7, 6, -18, 4, -4, 2, -10, 4, 8, 2, 2, -8],
    "LM": [-14, 3, 4, -14, 8, 9, 5, -8, 4, 0, -4, 0, -6],
    "RM": [-14, 3, 4, -14, 8, 9, 5, -8, 4, 0, -4, 0, -6],
    "LW": [-6, 1, 7, -28, 6, 10, 2, -14, 7, 1, -2, -2, -16],
    "RW": [-6, 1, 7, -28, 6, 10, 2, -14, 7, 1, -2, -2, -16],
    "ST": [7, -12, 1, -34, -18, 4, 0, 2, 1, -12, 7, 4, 0],
    "CF": [4, -4, 3, -26, -8, 0, 2, -2, 3, 2, 4, 3, -4],
}
# Elencos abaixo de 25 são o plantel real da fonte (Transfermarkt nos
# relatórios de comparação); completar com jogador inventado ou
# transferência fictícia violaria a composição até a janela de janeiro.
EXCECOES_ELENCO = {
    "everton": "plantel real de 22 na fonte; completar só com fonte verificada pós-janela",
    "austin_fc": "plantel real de 23 na fonte; completar só com fonte verificada pós-janela",
    "west_bromwich_albion": "plantel real de 23 na fonte; completar só com fonte verificada pós-janela",
    "arsenal": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "houston_dynamo": "plantel de 24 na fonte (25º seria 4º goleiro fora da seleção); pós-janela",
    "inter": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "leeds": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "levante": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "man_city": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "nottingham_forest": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "racing_santander": "plantel real de 24 na fonte; completar só com fonte verificada pós-janela",
    "roma": "plantel de 24 na fonte (25º seria 4º goleiro fora da seleção); pós-janela",
}

diff = []          # mudanças de overall/potential, auditáveis
contadores = collections.Counter()


def hash_int(texto, modulo):
    return int(hashlib.sha256(texto.encode()).hexdigest()[:8], 16) % modulo


def clamp(v, lo=5, hi=98):
    return max(lo, min(hi, int(round(v))))


def registrar(jog, campo, antes, depois, regra):
    if antes != depois:
        diff.append({"id": jog["id"], "nome": jog["name"],
                     "clubeId": jog.get("clubId"), "campo": campo,
                     "antes": antes, "depois": depois, "regra": regra})


def derivar(jog, campo, regra):
    jog.setdefault("provenance", {}).setdefault("derivedFields", {})[campo] = regra
    contadores[regra] += 1


# --- regras de materialização (nomeadas, determinísticas) -------------------

def regra_potencial_ausente(overall, idade):
    margem = (10 if idade <= 18 else 8 if idade == 19 else 7 if idade == 20
              else 6 if idade == 21 else 5 if idade == 22 else 4 if idade == 23
              else 3 if idade == 24 else 2 if idade <= 26 else 1 if idade <= 28 else 0)
    teto = 90 if overall >= 85 else 88 if overall >= 80 else 86
    return max(overall, min(overall + margem, teto))


def regra_atributos_ausentes(pid, posicao, overall):
    perfil = PERFIL_POSICAO[posicao]
    return {a: clamp(overall + perfil[i] + hash_int(f"{pid}:{a}", 7) - 3)
            for i, a in enumerate(ATTR13)}


def regra_salario(overall, idade):
    valor = 4200 * 1.17 ** (overall - 62)
    fator = 0.55 if idade < 21 else 0.8 if idade <= 23 else 0.7 if idade >= 36 \
        else 0.85 if idade >= 33 else 1.0
    return max(2000, int(round(valor * fator / 500.0)) * 500)


def regra_valor(overall, idade, potential):
    valor = 1_000_000 * 1.22 ** (overall - 66)
    fator = (1.15 if idade <= 20 else 1.25 if idade <= 23 else 1.0 if idade <= 28
             else 0.65 if idade <= 31 else 0.35 if idade <= 34 else 0.15)
    valor *= fator
    if idade <= 23 and potential - overall >= 6:
        valor *= 1.3
    passo = 100_000 if valor < 10_000_000 else 500_000
    return max(100_000, int(round(valor / passo)) * passo)


def regra_contrato(pid, idade, club_id):
    if club_id is None:
        return 0
    extra = hash_int(f"{pid}:contrato", 2)
    if idade <= 20:
        return 4 + extra
    if idade <= 26:
        return 3 + extra
    if idade <= 30:
        return 2 + extra
    if idade <= 33:
        return 1 + extra
    return 1


def regra_altura_peso(pid, posicao):
    base = {"GK": 190, "CB": 187, "ST": 184, "CF": 183}.get(posicao, 179)
    altura = base + hash_int(f"{pid}:altura", 11) - 5
    peso = round((altura - 100) * 0.92) + hash_int(f"{pid}:peso", 9) - 4
    return altura, peso


def regra_pe(pid, posicao):
    sorteio = hash_int(f"{pid}:pe", 100)
    limiar_esquerdo = 65 if posicao in ("LB", "LM", "LW") else 22
    if sorteio < limiar_esquerdo:
        return "LEFT"
    if sorteio >= 96:
        return "BOTH"
    return "RIGHT"


# --- balanceamento dos relatórios .md ---------------------------------------

def parse_balanceamento(caminho):
    resultado = {}
    for linha in Path(caminho).read_text(encoding="utf-8").splitlines():
        if not linha.startswith("|") or "→" not in linha:
            continue
        m_id = re.search(r"`([a-z0-9_]+)`", linha)
        if not m_id or m_id.group(1) == "marketValueEur":
            continue
        novos = [int(m.group(1)) for cel in linha.strip().strip("|").split("|")
                 for m in [re.search(r"→\s*\*\*(\d+)\*\*", cel)] if m]
        if len(novos) < 2:
            continue
        attrs = {SIGLAS[s]: int(v) for s, v in re.findall(
            r"\b(FIN|PAS|DRI|DES|CRU|RIT|RES|FOR|AGI|VIS|POS|COM|AGR|REF|SEG|MER|CHU)"
            r"\s+(\d+)", linha)}
        entrada = {"overall": novos[0], "potential": novos[1], "attrs": attrs}
        m_valor = re.search(r"`(\d{6,})`", linha)
        if m_valor:
            entrada["marketValueEur"] = int(m_valor.group(1))
        resultado[m_id.group(1)] = entrada
    return resultado


def aplicar_balanceamento(jogadores, tabela, regra):
    casados = 0
    for pid, novo in tabela.items():
        jog = jogadores.get(pid)
        if jog is None:
            continue
        casados += 1
        registrar(jog, "overall", jog["overall"], novo["overall"], regra)
        registrar(jog, "potential", jog.get("potential"), novo["potential"], regra)
        jog["overall"], jog["potential"] = novo["overall"], novo["potential"]
        if "marketValueEur" in novo:
            jog["marketValueEur"] = novo["marketValueEur"]
        attrs13 = {a: novo["attrs"][a] for a in ATTR13 if a in novo["attrs"]}
        if len(attrs13) == 13:
            jog["_attrs13"] = attrs13
        gk = {a: novo["attrs"][a] for a in ("reflexes", "handling", "diving", "kicking")
              if a in novo["attrs"]}
        if len(gk) == 4:
            jog["_attrs_gk"] = gk
    contadores[f"{regra}_casados"] += casados
    return casados


def parse_cores_pl(caminho):
    cores = {}
    for linha in Path(caminho).read_text(encoding="utf-8").splitlines():
        m = re.match(r"\|[^|]+\|\s*`([a-z0-9_]+)`\s*\|\s*`0x[0-9A-Fa-f]+`\s*→\s*"
                     r"`(0x[0-9A-Fa-f]{8})`\s*\|\s*`0x[0-9A-Fa-f]+`\s*→\s*"
                     r"`(0x[0-9A-Fa-f]{8})`", linha)
        if m:
            cores[m.group(1)] = ("#" + m.group(2)[2:].upper(),
                                 "#" + m.group(3)[2:].upper())
    return cores


def argb(valor):
    if isinstance(valor, str):
        v = valor.lstrip("#").upper()
        return "#" + (v if len(v) == 8 else "FF" + v)
    return "#%08X" % (valor & 0xFFFFFFFF)


def posicao(p):
    return POS_MAP.get(p, p)


def main():
    base = json.loads((RAIZ / "dados/base-convertida.json").read_text(encoding="utf-8"))
    ps = json.loads((CASA / "workspace/pro-soccer/repo/app/src/main/assets/base/"
                     "base-v1.json").read_text(encoding="utf-8"))

    jogadores = {}
    for bruto in base["jogadores"]:
        jog = {k.strip(): v for k, v in bruto.items()}
        jog["provenance"] = {"source": f"base-atual:{jog.pop('_fonte')}/"
                                       f"{jog.pop('_formato')}"}
        jogadores[jog["id"]] = jog
    clubes = {c["id"]: dict(c) for c in base["clubes"]}
    ligas = [dict(l) for l in base["ligas"]]

    # Kanu duplicado: mantém bah_kanu, aposenta bra_bah_kanu.
    jogadores.pop("bra_bah_kanu", None)

    # Ligue 1 do Pro Soccer como fonte de DADOS (verificada contra a
    # calibração abaixo; nenhum asset de lá entra).
    ps_clubes = {c[0]: c for c in ps["clubs"]}
    for cid, c in ps_clubes.items():
        if c[3] != "ligue_1" or cid in clubes:
            continue
        clubes[cid] = {"id": c[0], "name": c[1], "shortName": c[2],
                       "leagueId": c[3], "country": c[4], "reputation": c[5],
                       "primaryColorHex": c[6], "secondaryColorHex": c[7],
                       "stadiumName": c[8], "stadiumCapacity": c[9],
                       "transferBudgetEur": c[10], "weeklyWageBudgetEur": c[11],
                       "_fonte": "ligue1-pro-soccer-dados"}
    novos_ligue1 = movidos = 0
    for p in ps["players"]:
        if ps_clubes[p[5]][3] != "ligue_1" if p[5] in ps_clubes else True:
            continue
        if p[0] in jogadores:
            if jogadores[p[0]]["clubId"] == "free_agents":
                jogadores[p[0]]["clubId"] = p[5]
                jogadores[p[0]]["provenance"]["source"] += "+movido-ligue1"
                movidos += 1
            continue
        attrs = [int(x) for x in p[13].split(",")]
        jogadores[p[0]] = {
            "id": p[0], "name": p[1], "shortName": p[2], "age": p[3],
            "nationality": p[4], "clubId": p[5], "primaryPosition": p[6],
            "secondaryPositions": [s for s in p[7].split(",") if s],
            "overall": p[8], "potential": p[9], "marketValueEur": p[10],
            "weeklyWageEur": p[11], "contractYearsRemaining": p[12],
            "_attrs13": dict(zip(ATTR13, attrs[:13])),
            "_attrs_gk": dict(zip(("reflexes", "handling", "diving", "kicking"),
                                  attrs[13:17])),
            "provenance": {"source": "ligue1-pro-soccer-dados-estimado"},
        }
        novos_ligue1 += 1
    contadores["ligue1_jogadores_novos"] = novos_ligue1
    contadores["ligue1_agentes_livres_movidos"] = movidos

    # Estado "antes" p/ contagens: base convertida + Ligue 1, sem
    # balanceamento nem compressão de cauda (Kanu já removido).
    def retrato(jogs):
        clube_liga = {cid: c["leagueId"] for cid, c in clubes.items()}
        por_liga = {}
        for liga in ligas:
            ps_liga = [j for j in jogs.values()
                       if clube_liga.get(j["clubId"]) == liga["id"]]
            por_liga[liga["id"]] = {
                "jogadores": len(ps_liga),
                "overall90": sum(1 for j in ps_liga if j["overall"] >= 90),
                "potencial88": sum(1 for j in ps_liga
                                   if (j.get("potential") or 0) >= 88),
                "potencial90": sum(1 for j in ps_liga
                                   if (j.get("potential") or 0) >= 90)}
        livres = [j for j in jogs.values() if j["clubId"] == "free_agents"]
        por_liga["agentes_livres"] = {
            "jogadores": len(livres),
            "overall90": sum(1 for j in livres if j["overall"] >= 90),
            "potencial88": sum(1 for j in livres if (j.get("potential") or 0) >= 88),
            "potencial90": sum(1 for j in livres if (j.get("potential") or 0) >= 90)}
        return por_liga

    antes = retrato(jogadores)

    # Balanceamento editorial: top-50, depois lote 2 (mais recente).
    aplicar_balanceamento(jogadores, parse_balanceamento(
        CASA / "workspace/pro-manager-27/balanceamento-top50-overall.md"),
        "BALANCEAMENTO_TOP50_REVISADO")
    aplicar_balanceamento(jogadores, parse_balanceamento(
        CASA / "workspace/pro-manager-27/premier-league-balanceamento-lote2.md"),
        "BALANCEAMENTO_LOTE2_PL")

    # Materialização de campos ausentes por regra nomeada.
    for jog in jogadores.values():
        jog["primaryPosition"] = posicao(jog["primaryPosition"])
        jog["secondaryPositions"] = [posicao(s) for s in
                                     jog.get("secondaryPositions") or []]
        if jog.get("potential") is None:
            jog["potential"] = regra_potencial_ausente(jog["overall"], jog["age"])
            derivar(jog, "potential", "REGRA_POTENCIAL_AUSENTE")
            registrar(jog, "potential", None, jog["potential"],
                      "REGRA_POTENCIAL_AUSENTE")
        if not jog.get("marketValueEur"):
            jog["marketValueEur"] = regra_valor(jog["overall"], jog["age"],
                                               jog["potential"])
            derivar(jog, "marketValueEur", "REGRA_VALOR_AUSENTE_OU_ZERO")
        if jog.get("weeklyWageEur") is None:
            jog["weeklyWageEur"] = regra_salario(jog["overall"], jog["age"])
            derivar(jog, "weeklyWageEur", "REGRA_SALARIO_AUSENTE")
        if jog.get("heightCm") is None or jog.get("weightKg") is None:
            altura, peso = regra_altura_peso(jog["id"], jog["primaryPosition"])
            if jog.get("heightCm") is None:
                jog["heightCm"] = altura
                derivar(jog, "heightCm", "REGRA_ALTURA_PESO_POSICAO")
            if jog.get("weightKg") is None:
                jog["weightKg"] = peso
                derivar(jog, "weightKg", "REGRA_ALTURA_PESO_POSICAO")
        if not jog.get("preferredFoot"):
            jog["preferredFoot"] = regra_pe(jog["id"], jog["primaryPosition"])
            derivar(jog, "preferredFoot", "REGRA_PE_POSICAO_HASH")
        if jog.get("contractYearsRemaining") is None:
            jog["contractYearsRemaining"] = regra_contrato(
                jog["id"], jog["age"],
                None if jog["clubId"] == "free_agents" else jog["clubId"])
            derivar(jog, "contractYearsRemaining", "REGRA_CONTRATO_IDADE_HASH")

    # Potencial abaixo do overall em idade <= 30: sobe ao overall (regra).
    for jog in jogadores.values():
        if jog["age"] <= 30 and jog["potential"] < jog["overall"]:
            registrar(jog, "potential", jog["potential"], jog["overall"],
                      "REGRA_POTENCIAL_MINIMO_OVERALL_JOVEM")
            jog["potential"] = jog["overall"]

    # Compressão da cauda de potencial: 88+ raro (<=45), 90+ quase nunca
    # (<=12). Ranking editorial determinístico: potencial, overall,
    # juventude. Quem sai da cauda cai para o teto da faixa, nunca abaixo
    # do próprio overall.
    def ranking(j):
        return (-j["potential"], -j["overall"], j["age"], j["id"])

    candidatos90 = sorted((j for j in jogadores.values() if j["potential"] >= 90),
                          key=ranking)
    for jog in candidatos90[pd.POTENCIAL_90_MAIS_MAXIMO:]:
        novo = max(89, jog["overall"])
        registrar(jog, "potential", jog["potential"], novo,
                  "REGRA_CAUDA_POTENCIAL_90_QUASE_NUNCA")
        jog["potential"] = novo
    # Quem já tem overall 88+ (potencial não cai abaixo do overall) e quem
    # ficou na cauda 90+ ocupa vaga obrigatória dentro do teto de 45.
    candidatos88 = sorted(
        (j for j in jogadores.values() if j["potential"] >= 88),
        key=lambda j: (not (j["overall"] >= 88 or j["potential"] >= 90),
                       -j["potential"], -j["overall"], j["age"], j["id"]))
    for jog in candidatos88[pd.POTENCIAL_88_MAIS_MAXIMO:]:
        novo = max(87, jog["overall"])
        registrar(jog, "potential", jog["potential"], novo,
                  "REGRA_CAUDA_POTENCIAL_88_RARO")
        jog["potential"] = novo
    # Coerência valor/salário com a calibração: só corrige outlier além de
    # 3x (ou abaixo de 1/3) do esperado pela regra; fonte dentro da faixa
    # fica intacta.
    for jog in jogadores.values():
        esperado = regra_valor(jog["overall"], jog["age"], jog["potential"])
        if jog["marketValueEur"] > 3 * esperado or jog["marketValueEur"] * 3 < esperado:
            jog["marketValueEur"] = min(max(jog["marketValueEur"], esperado // 3),
                                        3 * esperado)
            derivar(jog, "marketValueEur", "REGRA_VALOR_COERENCIA_3X")
        esperado_sal = regra_salario(jog["overall"], jog["age"])
        if jog["weeklyWageEur"] > 3 * esperado_sal or \
                jog["weeklyWageEur"] * 3 < esperado_sal:
            jog["weeklyWageEur"] = min(max(jog["weeklyWageEur"], esperado_sal // 3),
                                       3 * esperado_sal)
            derivar(jog, "weeklyWageEur", "REGRA_SALARIO_COERENCIA_3X")

    # Atributos: fonte 13+GK -> modelo do núcleo (7+5+6+5), campos novos
    # derivados por regra nomeada a partir dos existentes.
    def atributos(jog):
        if "_attrs13" in jog:
            a13 = jog["_attrs13"]
        elif jog.get("technical"):
            a13 = {**jog["technical"], **jog["physical"], **jog["mental"]}
        else:
            a13 = regra_atributos_ausentes(jog["id"], jog["primaryPosition"],
                                           jog["overall"])
            derivar(jog, "attributes", "REGRA_ATRIBUTOS_AUSENTES_PERFIL_POSICAO")
        derivar(jog, "attributes.heading/technique/jumping/workRate/"
                     "leadership/decisionMaking", "REGRA_ATRIBUTOS_NOVOS_DERIVADOS")
        tecnico = {"finishing": a13["finishing"], "passing": a13["passing"],
                   "dribbling": a13["dribbling"], "tackling": a13["tackling"],
                   "heading": clamp((a13["strength"] + a13["positioning"]) / 2),
                   "crossing": a13["crossing"],
                   "technique": clamp((a13["dribbling"] + a13["passing"]) / 2)}
        fisico = {"pace": a13["pace"], "stamina": a13["stamina"],
                  "strength": a13["strength"], "agility": a13["agility"],
                  "jumping": clamp((a13["strength"] + a13["agility"]) / 2)}
        mental = {"vision": a13["vision"], "positioning": a13["positioning"],
                  "composure": a13["composure"],
                  "workRate": clamp((a13["stamina"] + a13["aggression"]) / 2),
                  "leadership": clamp(a13["composure"] * 0.6 +
                                      min(jog["age"], 40) * 0.9),
                  "decisionMaking": clamp((a13["vision"] + a13["composure"]) / 2)}
        goleiro = None
        if jog["primaryPosition"] == "GK":
            gk = jog.get("_attrs_gk") or jog.get("goalkeeping")
            if not gk:
                ovr = jog["overall"]
                gk = {"reflexes": clamp(ovr + 1), "handling": clamp(ovr - 1),
                      "diving": clamp(ovr), "kicking": clamp(ovr - 6)}
                derivar(jog, "attributes.goalkeeper", "REGRA_ATRIBUTOS_GOLEIRO_AUSENTES")
            goleiro = {"reflexes": gk["reflexes"], "handling": gk["handling"],
                       "aerialReach": clamp((gk["handling"] +
                                             (jog["heightCm"] - 150)) / 1.4),
                       "oneOnOne": gk["diving"],
                       "distribution": clamp((gk["kicking"] + a13["passing"]) / 2)}
            derivar(jog, "attributes.goalkeeper.aerialReach/oneOnOne/distribution",
                    "REGRA_ATRIBUTOS_GOLEIRO_NOVOS_DERIVADOS")
        resultado = {"technical": tecnico, "physical": fisico,
                     "mental": mental, "goalkeeper": goleiro}
        # Coerência atributo-chave x overall: só o extremo (>15 de média
        # dos atributos-chave da posição) é puxado metade do caminho.
        chaves = {"GK": [("goalkeeper", "reflexes"), ("goalkeeper", "handling")],
                  "CB": [("technical", "tackling"), ("mental", "positioning")],
                  "LB": [("technical", "tackling"), ("physical", "pace")],
                  "RB": [("technical", "tackling"), ("physical", "pace")],
                  "DM": [("technical", "tackling"), ("technical", "passing")],
                  "CM": [("technical", "passing"), ("mental", "vision")],
                  "AM": [("technical", "passing"), ("mental", "vision")],
                  "LM": [("technical", "crossing"), ("physical", "pace")],
                  "RM": [("technical", "crossing"), ("physical", "pace")],
                  "LW": [("technical", "dribbling"), ("physical", "pace")],
                  "RW": [("technical", "dribbling"), ("physical", "pace")],
                  "ST": [("technical", "finishing"), ("mental", "positioning")],
                  "CF": [("technical", "finishing"), ("technical", "passing")]}
        pares = chaves[jog["primaryPosition"]]
        media = sum(resultado[b][c] for b, c in pares) / len(pares)
        if abs(media - jog["overall"]) > 15:
            ajuste = round((jog["overall"] - media) / 2)
            for bloco, campo in pares:
                resultado[bloco][campo] = clamp(resultado[bloco][campo] + ajuste)
            derivar(jog, "attributes.keyCoherence",
                    "REGRA_ATRIBUTOS_COERENCIA_POSICAO_15")
        return resultado

    # Clubes: cores PL revisadas, reputação 0..100, campos faltantes.
    cores_pl = parse_cores_pl(CASA / "workspace/pro-manager-27/"
                              "premier-league-cores-clubes.md")
    clubes_saida = []
    for cid in sorted(clubes, key=lambda c: (clubes[c]["leagueId"], clubes[c]["name"])):
        c = clubes[cid]
        primaria, secundaria = argb(c["primaryColorHex"]), \
            argb(c["secondaryColorHex"]) if c.get("secondaryColorHex") else None
        if cid in cores_pl:
            primaria, secundaria = argb(cores_pl[cid][0]), argb(cores_pl[cid][1])
            contadores["cores_pl_revisadas"] += 1
        if secundaria is None:
            secundaria = "#FFF26522" if cid == "venezia" else primaria
            contadores["cor_secundaria_derivada"] += 1
        reputacao = c["reputation"]
        if reputacao <= 5:
            reputacao = {5: 90, 4: 78, 3: 64, 2: 50, 1: 36}[reputacao]
            reputacao += 2 if c["transferBudgetEur"] >= 80_000_000 else \
                1 if c["transferBudgetEur"] >= 40_000_000 else \
                -1 if c["transferBudgetEur"] < 10_000_000 else 0
            reputacao = max(1, min(100, reputacao))
            contadores["reputacao_convertida_0a100"] += 1
        clubes_saida.append({
            "id": cid, "name": c["name"], "shortName": c["shortName"][:5],
            "leagueId": c["leagueId"], "countryName": c["country"],
            "reputation": reputacao, "primaryColorArgb": primaria,
            "secondaryColorArgb": secundaria,
            "stadiumName": c.get("stadiumName") or
                           ("Stadio Pier Luigi Penzo" if cid == "venezia" else None),
            "stadiumCapacity": c.get("stadiumCapacity"),
            "transferBudgetEur": c["transferBudgetEur"],
            "initialCashEur": c.get("initialCashEur", 0),
            "operatingCostWeeklyEur": c.get("operatingCostWeeklyEur", 0),
            "weeklyWageBudgetEur": c["weeklyWageBudgetEur"],
            "fanLoyalty": c.get("fanLoyalty", 60),
            "academyLevel": c.get("academyLevel", 3),
            "sponsorName": c.get("sponsorName"),
            "sponsorWeeklyIncomeEur": c.get("sponsorWeeklyIncomeEur", 0),
            "ticketPriceEur": c.get("ticketPriceEur", 30),
            "foundedYear": c.get("foundedYear"),
            "conference": c.get("conference"),
            "provenance": {"source": c.get("_fonte", "base-atual")},
        })

    jogadores_saida = []
    for jog in sorted(jogadores.values(),
                      key=lambda j: (j["clubId"] == "free_agents", j["clubId"],
                                     -j["overall"], j["id"])):
        anos = jog["contractYearsRemaining"]
        jogadores_saida.append({
            "id": jog["id"], "name": jog["name"], "shortName": jog["shortName"],
            "age": jog["age"], "nationality": jog["nationality"],
            "clubId": None if jog["clubId"] == "free_agents" else jog["clubId"],
            "primaryPosition": jog["primaryPosition"],
            # Sem duplicata e sem a primária: duas posições da fonte podem
            # mapear para a mesma posição do núcleo (ex.: LM, LM), e o
            # validador do pacote recusa secundária repetida.
            "secondaryPositions": list(dict.fromkeys(
                s for s in jog["secondaryPositions"]
                if s != jog["primaryPosition"])),
            "overall": jog["overall"], "potential": jog["potential"],
            "marketValueEur": jog["marketValueEur"],
            "weeklyWageEur": jog["weeklyWageEur"],
            "heightCm": jog["heightCm"], "weightKg": jog["weightKg"],
            "preferredFoot": jog["preferredFoot"],
            "contractUntilSeasonYear": ANO_INICIAL + anos if anos else ANO_INICIAL,
            "contractYearsRemaining": anos,
            "attributes": atributos(jog),
            "provenance": jog["provenance"],
        })

    # Recalibração derivada (auditoria de sanidade): a reputação da fonte
    # é grossa (64 em 72 clubes) e 50 clubes nasciam com folha acima do
    # orçamento declarado. Regras registradas, originais em provenance;
    # overall/potential de jogador não muda aqui.
    PRESTIGIO_LIGA = {"premier_league": 4, "la_liga": 3, "serie_a": 2,
                      "bundesliga": 2, "ligue_1": 1, "brasileirao": 0,
                      "mls": -2, "championship": -4}
    MARGEM_FOLHA_LIGA = {"premier_league": 0.15, "la_liga": 0.12,
                         "serie_a": 0.12, "bundesliga": 0.12,
                         "ligue_1": 0.12, "brasileirao": 0.10,
                         "mls": 0.10, "championship": 0.08}
    LINHAS_XI = {"GK": ["GK"], "DEF": ["LB", "CB", "RB"],
                 "MID": ["DM", "CM", "AM", "LM", "RM"],
                 "ATT": ["LW", "RW", "ST", "CF"]}
    elenco_por_clube = collections.defaultdict(list)
    for jog in jogadores_saida:
        if jog["clubId"]:
            elenco_por_clube[jog["clubId"]].append(jog)

    def xi_provavel(elenco):
        usados, xi = set(), []
        for linha, vagas in (("GK", 1), ("DEF", 4), ("MID", 3), ("ATT", 3)):
            candidatos = sorted(
                (j for j in elenco if j["id"] not in usados and any(
                    pos in LINHAS_XI[linha] for pos in
                    [j["primaryPosition"]] + j["secondaryPositions"])),
                key=lambda j: (-j["overall"], j["id"]))[:vagas]
            xi += candidatos
            usados |= {j["id"] for j in candidatos}
        return statistics.mean(j["overall"] for j in xi)

    valor_elenco = {cid: sum(j["marketValueEur"] for j in elenco)
                    for cid, elenco in elenco_por_clube.items()}
    mediana_valor_liga = {}
    for clube in clubes_saida:
        mediana_valor_liga.setdefault(clube["leagueId"], []).append(
            valor_elenco[clube["id"]])
    mediana_valor_liga = {liga: statistics.median(valores)
                          for liga, valores in mediana_valor_liga.items()}
    forca = {}
    for clube in clubes_saida:
        xi = xi_provavel(elenco_por_clube[clube["id"]])
        ajuste_valor = max(-3.0, min(3.0, 2.0 * math.log2(
            valor_elenco[clube["id"]] / mediana_valor_liga[clube["leagueId"]])))
        forca[clube["id"]] = {
            "xi": xi, "ajusteLiga": PRESTIGIO_LIGA[clube["leagueId"]],
            "ajusteValor": ajuste_valor,
            "score": xi + PRESTIGIO_LIGA[clube["leagueId"]] + ajuste_valor}
    # Âncoras da própria base: média preservada (não infla receita/
    # bilheteria no agregado) e dispersão +15% para desfazer os baldes
    # grossos da fonte sem inventar escala nova.
    media_score = statistics.mean(f["score"] for f in forca.values())
    media_reputacao_original = statistics.mean(
        c["reputation"] for c in clubes_saida)

    def correlacao(xs, ys):
        mx, my = statistics.mean(xs), statistics.mean(ys)
        return (sum((x - mx) * (y - my) for x, y in zip(xs, ys)) /
                math.sqrt(sum((x - mx) ** 2 for x in xs) *
                          sum((y - my) ** 2 for y in ys)))

    reputacao_antes = [c["reputation"] for c in clubes_saida]
    folha_acima_antes = 0
    orcamento_elevado = 0
    # Sanidade de orçamento/caixa: o orçamento de transferência da fonte
    # é são (sem zero/negativo, correlação 0,84 com a reputação derivada)
    # e não é tocado. O defasado demonstrável é outro: (a) patrocínio
    # zero em 17 dos 18 clubes da Ligue 1 (a fonte de dados não traz o
    # campo; o PSG, da base atual, traz) e (b) caixa inicial ausente
    # para todos — sem ele todo clube nasce com saldo 0, saúde
    # RESTRICTED e proibido de pagar taxa apesar do orçamento.
    # Âncora do patrocínio: mediana de patrocínio anual/orçamento dos
    # clubes que declaram patrocínio (0,88 na v1).
    razao_patrocinio = statistics.median(
        c["sponsorWeeklyIncomeEur"] * 52 / c["transferBudgetEur"]
        for c in clubes_saida if c["sponsorWeeklyIncomeEur"] > 0)
    patrocinio_derivado = 0
    caixa_derivado = 0
    operacional_derivado = 0
    economia_semanal = []

    # Estimativas iniciais de comissão/academia replicando as fórmulas
    # do núcleo (StaffEngine.initializeClubStaff sem jitter e com
    # especialidade geral; AcademyEngine.developmentForPackage com o
    # nível declarado). Servem só para remediar o caixa inicial: a
    # comissão real nasce com jitter/especialidade e pode custar um
    # pouco mais — o colchão de 12 semanas contra a referência de 8 da
    # saúde financeira absorve a diferença.
    def comissao_estimada(reputacao, nivel_academia):
        instalacoes = (5 if reputacao >= 80 else 4 if reputacao >= 68
                       else 3 if reputacao >= 54 else 2 if reputacao >= 40
                       else 1)
        qualidades = [
            min(100, 32 + reputacao * 55 // 100 + instalacoes * 2),
            min(100, 30 + reputacao * 50 // 100 + instalacoes * 2),
            30 + reputacao * 55 // 100,
            28 + reputacao * 55 // 100,
            min(100, 30 + reputacao * 55 // 100 + nivel_academia * 2)]
        bases = [4500, 2600, 3000, 1900, 3000]
        total = 0
        for base, qualidade in zip(bases, qualidades):
            bruto = base * (qualidade * qualidade * 1000 // 3600) // 1000
            total += max(250, (bruto + 25) // 50 * 50)
        nivel_olheiro = (4 if reputacao >= 85 else 3 if reputacao >= 70
                         else 2 if reputacao >= 55 else 1)
        quantidade = nivel_olheiro
        salarios_olheiro = [600, 1200, 2200, 3600, 5500]
        for indice in range(quantidade):
            nivel = nivel_olheiro if indice == 0 else max(1, nivel_olheiro - 1)
            # Especialidade geral, região WORLD (x1,1) como na criação.
            total += salarios_olheiro[nivel - 1] * 1100 // 1000
        return total

    def academia_estimada(reputacao, nivel_academia):
        investimento_base = {1: 2000, 2: 5000, 3: 12000, 4: 28000,
                             5: 60000}[nivel_academia]
        investimento = investimento_base * (50 + reputacao) // 100
        # Gestão inicializada: diretor de base está na folha de staff.
        return investimento + nivel_academia ** 2 * 400
    for clube in clubes_saida:
        f = forca[clube["id"]]
        derivada = max(1, min(100, int(
            media_reputacao_original + 1.15 * (f["score"] - media_score)
            + 0.5)))
        clube["provenance"]["originalReputation"] = clube["reputation"]
        clube["provenance"].setdefault("derivedFields", {})["reputation"] = (
            "reputacao-derivada: mediaOriginal + 1.15*(XI provavel 4-3-3 "
            "+ prestigio da liga + 2*log2(valor do elenco/mediana da liga) "
            "limitado a +-3 - media do score)")
        clube["provenance"]["reputationDerivation"] = {
            "xiOverall": round(f["xi"], 2),
            "leagueAdjustment": f["ajusteLiga"],
            "squadValueAdjustment": round(f["ajusteValor"], 2),
            "strengthScore": round(f["score"], 2)}
        clube["reputation"] = derivada
        contadores["reputacao_derivada"] += 1

        folha = sum(j["weeklyWageEur"]
                    for j in elenco_por_clube[clube["id"]])
        if folha > clube["weeklyWageBudgetEur"]:
            folha_acima_antes += 1
        margem = MARGEM_FOLHA_LIGA[clube["leagueId"]]
        piso = math.ceil(folha * (1.0 + margem) / 5000) * 5000
        if piso > clube["weeklyWageBudgetEur"]:
            clube["provenance"]["originalWeeklyWageBudgetEur"] = (
                clube["weeklyWageBudgetEur"])
            clube["provenance"].setdefault("derivedFields", {})[
                "weeklyWageBudgetEur"] = (
                f"piso-folha: folha inicial real + {margem:.0%} de margem "
                f"da liga, arredondado para cima em multiplos de 5000; "
                f"folha inicial {folha}")
            clube["weeklyWageBudgetEur"] = piso
            orcamento_elevado += 1
            contadores["orcamento_folha_elevado_piso"] += 1

        if clube["sponsorWeeklyIncomeEur"] <= 0:
            derivado = math.ceil(
                clube["transferBudgetEur"] * razao_patrocinio / 52 / 5000) * 5000
            clube["provenance"]["originalSponsorWeeklyIncomeEur"] = (
                clube["sponsorWeeklyIncomeEur"])
            clube["provenance"].setdefault("derivedFields", {})[
                "sponsorWeeklyIncomeEur"] = (
                f"patrocinio-ausente: orcamento de transferencia x "
                f"{razao_patrocinio:.2f} (mediana patrocinio anual/"
                f"orcamento dos clubes que declaram) / 52, arredondado "
                f"para cima em multiplos de 5000")
            clube["sponsorWeeklyIncomeEur"] = derivado
            patrocinio_derivado += 1
            contadores["patrocinio_derivado_ausente"] += 1

        # Custo operacional semanal derivado: a fonte não traz o campo
        # e o estado inicial nascia com operação zero — a saúde
        # financeira subestimava a queima e o caixa nunca pagava
        # estádio/administração/deslocamento. Regra registrada: 5% da
        # folha inicial de jogadores + capacidade x reputação derivada
        # / 200 (€0,28-0,45 por assento/semana), arredondado para cima
        # em múltiplos de €500. Fora daqui ficam folha de jogadores,
        # comissão e academia, que já têm cobrança própria — nada é
        # contado duas vezes. Capacidade ausente usa o padrão de
        # 12.000 do núcleo. Medido antes: operação zero distorcia a
        # referência de saúde em ~14% da queima mediana.
        capacidade = clube["stadiumCapacity"] or 12_000
        operacional = math.ceil(
            (0.05 * folha + capacidade * derivada / 200) / 500) * 500
        clube["provenance"]["originalOperatingCostWeeklyEur"] = (
            clube["operatingCostWeeklyEur"] or None)
        clube["provenance"].setdefault("derivedFields", {})[
            "operatingCostWeeklyEur"] = (
            f"custo-operacional: 5% da folha inicial {folha} + "
            f"capacidade {capacidade} x reputacao derivada {derivada} "
            f"/ 200, arredondado para cima em multiplos de 500; fora "
            f"folha de jogadores/comissao/academia (cobranca propria)")
        clube["operatingCostWeeklyEur"] = operacional
        operacional_derivado += 1
        contadores["custo_operacional_derivado"] += 1

        # Caixa inicial remedido com a economia semanal completa:
        # orçamento de transferência integral mais 12 semanas de queima
        # líquida total (folha de jogadores + comissão estimada +
        # academia estimada + operação derivada − patrocínio, piso de
        # €750 mil), arredondado para cima em múltiplos de €100 mil.
        # Bilheteria esperada não entra no colchão de propósito: ela
        # depende de calendário/forma e a referência de saúde (8
        # semanas de queima) também não a conta — gastar o orçamento
        # inteiro continua deixando o clube HEALTHY, sem caixa rico
        # demais além do orçamento + um trimestre de queima.
        comissao = comissao_estimada(derivada, clube["academyLevel"])
        academia = academia_estimada(derivada, clube["academyLevel"])
        queima_semanal = max(
            0, folha + comissao + academia + operacional
            - clube["sponsorWeeklyIncomeEur"])
        colchao = max(12 * queima_semanal, 750_000)
        caixa = math.ceil(
            (clube["transferBudgetEur"] + colchao) / 100_000) * 100_000
        clube["provenance"]["originalInitialCashEur"] = (
            clube["initialCashEur"] or None)
        clube["provenance"].setdefault("derivedFields", {})[
            "initialCashEur"] = (
            f"caixa-inicial: orcamento de transferencia + 12 semanas de "
            f"queima liquida total (folha {folha} + comissao estimada "
            f"{comissao} + academia estimada {academia} + operacao "
            f"{operacional} - patrocinio "
            f"{clube['sponsorWeeklyIncomeEur']}, piso 750000), "
            f"arredondado para cima em multiplos de 100000")
        clube["initialCashEur"] = caixa
        caixa_derivado += 1
        contadores["caixa_inicial_derivado"] += 1

        # Economia semanal inicial medida para o relatório: bilheteria
        # esperada com forma neutra (ocupação do FinanceEngine) e
        # jogos em casa da liga diluídos em 52 semanas.
        rodadas = next(l["totalRounds"] for l in ligas
                       if l["id"] == clube["leagueId"])
        ocupacao = min(0.98, max(0.25, 0.50 + derivada * 0.004))
        bilheteria_jogo = int(capacidade * ocupacao) * clube["ticketPriceEur"]
        economia_semanal.append({
            "clubId": clube["id"], "leagueId": clube["leagueId"],
            "patrocinio": clube["sponsorWeeklyIncomeEur"],
            "folhaJogadores": folha, "comissaoEstimada": comissao,
            "academiaEstimada": academia, "operacional": operacional,
            "bilheteriaEsperadaSemana": bilheteria_jogo * (rodadas / 2) / 52,
            "queimaLiquida": queima_semanal})
    reputacao_depois = [c["reputation"] for c in clubes_saida]
    xi_todos = [forca[c["id"]]["xi"] for c in clubes_saida]
    recalibracao = {
        "reputacao": {
            "antes": {"min": min(reputacao_antes), "max": max(reputacao_antes),
                      "media": round(statistics.mean(reputacao_antes), 2),
                      "distintos": len(set(reputacao_antes)),
                      "maiorBalde": max(collections.Counter(
                          reputacao_antes).values()),
                      "correlacaoXi": round(correlacao(
                          reputacao_antes, xi_todos), 3)},
            "depois": {"min": min(reputacao_depois),
                       "max": max(reputacao_depois),
                       "media": round(statistics.mean(reputacao_depois), 2),
                       "distintos": len(set(reputacao_depois)),
                       "maiorBalde": max(collections.Counter(
                           reputacao_depois).values()),
                       "correlacaoXi": round(correlacao(
                           reputacao_depois, xi_todos), 3)},
            "deltaMaiorIgual10": sum(
                1 for a, d in zip(reputacao_antes, reputacao_depois)
                if abs(d - a) >= 10)},
        "folha": {"clubesAcimaDoOrcamentoAntes": folha_acima_antes,
                  "orcamentosElevadosAoPiso": orcamento_elevado,
                  "clubesAcimaDoOrcamentoDepois": sum(
                      1 for c in clubes_saida
                      if sum(j["weeklyWageEur"]
                             for j in elenco_por_clube[c["id"]])
                      > c["weeklyWageBudgetEur"])},
        "financas": {
            "orcamentoTransferencia": {
                "min": min(c["transferBudgetEur"] for c in clubes_saida),
                "mediana": int(statistics.median(
                    c["transferBudgetEur"] for c in clubes_saida)),
                "max": max(c["transferBudgetEur"] for c in clubes_saida),
                "zeroOuNegativo": sum(
                    1 for c in clubes_saida
                    if c["transferBudgetEur"] <= 0),
                "correlacaoLogReputacao": round(correlacao(
                    [math.log(c["transferBudgetEur"])
                     for c in clubes_saida], reputacao_depois), 3),
                "tocado": 0},
            "patrocinioDerivadoAusente": patrocinio_derivado,
            "razaoPatrocinioAnualOrcamento": round(razao_patrocinio, 3),
            "custoOperacionalDerivado": operacional_derivado,
            "custoOperacionalSemanal": {
                "min": min(c["operatingCostWeeklyEur"] for c in clubes_saida),
                "mediana": int(statistics.median(
                    c["operatingCostWeeklyEur"] for c in clubes_saida)),
                "max": max(c["operatingCostWeeklyEur"] for c in clubes_saida)},
            "economiaSemanalInicialMediana": {
                campo: int(statistics.median(
                    e[campo] for e in economia_semanal))
                for campo in ("patrocinio", "folhaJogadores",
                              "comissaoEstimada", "academiaEstimada",
                              "operacional", "bilheteriaEsperadaSemana",
                              "queimaLiquida")},
            "caixaInicialDerivado": caixa_derivado,
            "caixaInicial": {
                "min": min(c["initialCashEur"] for c in clubes_saida),
                "mediana": int(statistics.median(
                    c["initialCashEur"] for c in clubes_saida)),
                "max": max(c["initialCashEur"] for c in clubes_saida)}}}

    ligas_saida = [{
        "id": l["id"], "name": l["name"], "countryCode": PAIS_CODIGO[l["id"]],
        "countryName": l["country"], "tier": l["tier"],
        "totalRounds": l["totalRounds"],
        "clubIds": sorted(c["id"] for c in clubes_saida
                          if c["leagueId"] == l["id"]),
    } for l in ligas]

    elencos = collections.Counter(j["clubId"] for j in jogadores_saida
                                  if j["clubId"])
    excecoes = [{"clubId": cid, "size": elencos[cid], "reason": motivo,
                 "source": "relatorios-transfermarkt-comparacao"}
                for cid, motivo in sorted(EXCECOES_ELENCO.items())
                if not (pd.ELENCO_MINIMO <= elencos[cid] <= pd.ELENCO_MAXIMO)]

    pacote = {
        "schemaVersion": pd.SCHEMA_VERSION, "contentVersion": 1,
        "packageId": "pro-manager-base", "season": TEMPORADA,
        "changelog": ["v1: base atual corrigida (Kanu duplicado removido), "
                      "Ligue 1 completa como fonte de dados verificada, "
                      "balanceamento conservador top-50 + lote 2 + cauda de "
                      "potencial, campos ausentes materializados por regra, "
                      "cores da Premier League revisadas",
                      "recalibracao derivada: reputacao por XI provavel + "
                      "prestigio da liga + valor do elenco (original em "
                      "provenance) e piso de orcamento de folha por liga "
                      "sobre a folha inicial real",
                      "sanidade de orcamento/caixa: orcamento de "
                      "transferencia da fonte mantido (sao, sem zero); "
                      "patrocinio ausente derivado pela mediana "
                      "patrocinio anual/orcamento e caixa inicial "
                      "derivado (orcamento + 12 semanas de queima "
                      "liquida), originais em provenance",
                      "custo operacional semanal derivado (5% da folha "
                      "inicial + capacidade x reputacao / 200) e caixa "
                      "inicial remedido com comissao/academia estimadas "
                      "e operacao na queima; originais ausentes em "
                      "provenance"],
        "retiredPlayerIds": ["bra_bah_kanu"],
        "squadExceptions": excecoes,
        "leagues": ligas_saida, "clubs": clubes_saida,
        "players": jogadores_saida,
    }
    pacote["checksumSha256"] = pd.checksum(pacote)
    erros = pd.validar(pacote)
    if erros:
        print("VALIDAÇÃO FALHOU:", *erros[:40], sep="\n- ")
        return 1

    saida = RAIZ / "dados/pacote-v1.json"
    saida.write_text(json.dumps(pacote, ensure_ascii=False, indent=1) + "\n",
                     encoding="utf-8")
    depois = pd.contagens_por_liga(pacote)
    relatorio = {"antes": antes, "depois": depois,
                 "contadores": dict(sorted(contadores.items())),
                 "diff_total": len(diff),
                 "diff_por_regra": dict(collections.Counter(
                     d["regra"] for d in diff)),
                 "checksumSha256": pacote["checksumSha256"],
                 "recalibracao": recalibracao,
                 "clubes": len(clubes_saida), "jogadores": len(jogadores_saida)}
    (RAIZ / "dados/base-v1-relatorio.json").write_text(
        json.dumps(relatorio, ensure_ascii=False, indent=1) + "\n",
        encoding="utf-8")
    (RAIZ / "dados/base-v1-diff.json").write_text(
        json.dumps(sorted(diff, key=lambda d: (d["regra"], d["id"], d["campo"])),
                   ensure_ascii=False, indent=1) + "\n", encoding="utf-8")

    linhas = ["# Base v1 — relatório de correção e balanceamento", "",
              f"Pacote `dados/pacote-v1.json` · schema {pd.SCHEMA_VERSION} · "
              f"conteúdo v1 · checksum `{pacote['checksumSha256'][:16]}…` · "
              f"{len(clubes_saida)} clubes · {len(jogadores_saida)} jogadores.",
              "", "## Contagens por liga (antes → depois)", "",
              "| Liga | Jogadores | Overall 90+ | Potencial 88+ | Potencial 90+ |",
              "|---|---:|---:|---:|---:|"]
    for liga in ligas_saida + [{"id": "agentes_livres", "name": "Agentes livres"}]:
        a, d = antes[liga["id"]], depois[liga["id"]]
        linhas.append(f"| {liga['name']} | {a['jogadores']} → {d['jogadores']} "
                      f"| {a['overall90']} → {d['overall90']} "
                      f"| {a['potencial88']} → {d['potencial88']} "
                      f"| {a['potencial90']} → {d['potencial90']} |")
    tot_a = {k: sum(v[k] for v in antes.values()) for k in
             ("jogadores", "overall90", "potencial88", "potencial90")}
    tot_d = {k: sum(v[k] for v in depois.values()) for k in tot_a}
    linhas.append(f"| **Total** | **{tot_a['jogadores']} → {tot_d['jogadores']}** "
                  f"| **{tot_a['overall90']} → {tot_d['overall90']}** "
                  f"| **{tot_a['potencial88']} → {tot_d['potencial88']}** "
                  f"| **{tot_a['potencial90']} → {tot_d['potencial90']}** |")
    linhas += ["", "## Diff de overall/potential (auditável)", "",
               f"{len(diff)} alterações registradas em `dados/base-v1-diff.json`, "
               "cada uma com id, campo, antes, depois e regra:", ""]
    for regra, n in sorted(collections.Counter(d["regra"] for d in diff).items()):
        linhas.append(f"- `{regra}`: {n}")
    linhas += ["", "## Regras de materialização/coerência aplicadas", ""]
    for regra, n in sorted(contadores.items()):
        linhas.append(f"- `{regra}`: {n}")
    linhas += ["", "## Exceções de elenco (25–27)", "",
               "Plantéis reais abaixo de 25 mantidos como exceção listada no "
               "pacote; completar só com fonte verificada depois da janela de "
               "janeiro, sem jogador inventado nem transferência fictícia:", ""]
    for exc in excecoes:
        linhas.append(f"- `{exc['clubId']}`: {exc['size']} — {exc['reason']}")
    rep_a = recalibracao["reputacao"]["antes"]
    rep_d = recalibracao["reputacao"]["depois"]
    linhas += ["", "## Recalibração derivada de reputação e folha", "",
               "- Reputação derivada por regra registrada (XI provável "
               "4-3-3 + prestígio da liga + valor do elenco contra a "
               "mediana da liga, média original preservada, dispersão "
               "+15%); original e componentes em `provenance` de cada "
               "clube. Antes: "
               f"{rep_a['min']}–{rep_a['max']}, média {rep_a['media']}, "
               f"{rep_a['distintos']} valores distintos, maior balde "
               f"{rep_a['maiorBalde']} clubes, correlação com o XI "
               f"{rep_a['correlacaoXi']}. Depois: "
               f"{rep_d['min']}–{rep_d['max']}, média {rep_d['media']}, "
               f"{rep_d['distintos']} distintos, maior balde "
               f"{rep_d['maiorBalde']}, correlação {rep_d['correlacaoXi']}; "
               f"{recalibracao['reputacao']['deltaMaiorIgual10']} clubes "
               "mudaram 10+ pontos.",
               "- Piso de orçamento de folha: folha inicial real + margem "
               "da liga (Premier League 15%; La Liga/Serie A/Bundesliga/"
               "Ligue 1 12%; Brasileirão/MLS 10%; Championship 8%), "
               "arredondado para cima em múltiplos de €5 mil, só elevando. "
               f"{recalibracao['folha']['clubesAcimaDoOrcamentoAntes']} "
               "clubes nasciam com folha acima do orçamento; "
               f"{recalibracao['folha']['orcamentosElevadosAoPiso']} "
               "orçamentos elevados ao piso e "
               f"{recalibracao['folha']['clubesAcimaDoOrcamentoDepois']} "
               "acima depois. Original em `provenance` quando elevado.",
               "- Overall/potential de jogador não muda nesta recalibração.",
               "", "## Sanidade de orçamento de transferência e caixa inicial", "",
               "- Orçamento de transferência da fonte é são e não foi "
               "tocado: "
               f"€{recalibracao['financas']['orcamentoTransferencia']['min'] / 1e6:.1f}–"
               f"{recalibracao['financas']['orcamentoTransferencia']['max'] / 1e6:.0f} mi, "
               f"mediana €{recalibracao['financas']['orcamentoTransferencia']['mediana'] / 1e6:.0f} mi, "
               "nenhum zero/negativo, correlação log×reputação "
               f"{recalibracao['financas']['orcamentoTransferencia']['correlacaoLogReputacao']}. "
               "Razões altas da MLS e baixas da Premier League/Barcelona "
               "são característica de liga/clube, não erro demonstrável.",
               f"- Patrocínio ausente derivado em "
               f"{recalibracao['financas']['patrocinioDerivadoAusente']} clubes "
               "(Ligue 1 sem o campo na fonte): orçamento × "
               f"{recalibracao['financas']['razaoPatrocinioAnualOrcamento']} "
               "(mediana patrocínio anual/orçamento de quem declara) / 52; "
               "original 0 em `provenance`.",
               f"- Caixa inicial derivado nos "
               f"{recalibracao['financas']['caixaInicialDerivado']} clubes "
               "(ausente na fonte; sem ele todo clube nascia com saldo 0, "
               "saúde restrita e proibido de pagar taxa): orçamento de "
               "transferência + 12 semanas de queima líquida (folha − "
               "patrocínio, piso €750 mil). Depois: "
               f"€{recalibracao['financas']['caixaInicial']['min'] / 1e6:.1f}–"
               f"{recalibracao['financas']['caixaInicial']['max'] / 1e6:.0f} mi, "
               f"mediana €{recalibracao['financas']['caixaInicial']['mediana'] / 1e6:.1f} mi. "
               "Original ausente em `provenance`.",
               "", "## Proveniência e pendências honestas", "",
               "- Fonte principal: `dados/base-convertida.json` (cópia local; "
               "staging do PR #7 excluído na auditoria). Fonte oficial continua "
               "sendo checkout limpo do remoto: regenerar e comparar checksum "
               "quando houver checkout.",
               "- Ligue 1: dados montados para o Pro Soccer, verificados aqui "
               "contra a calibração (ninguém 90+, elencos 25, IDs únicos); "
               "nomes reais, números estimados na origem, marcados em "
               "`provenance.source`. Nenhum asset do Pro Soccer foi usado.",
               "- Elencos não atualizados para depois da janela de janeiro; "
               "composição ficcional 2026/27 mantida.",
               "- Campo derivado leva a regra em `provenance.derivedFields`; "
               "valor/salário de fonte só foi tocado fora da faixa de 3x da "
               "regra de coerência.", ""]
    (RAIZ / "dados/base-v1-relatorio.md").write_text("\n".join(linhas),
                                                     encoding="utf-8")
    print(json.dumps(relatorio, ensure_ascii=False, indent=1))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
