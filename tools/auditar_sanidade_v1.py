#!/usr/bin/env python3
"""Auditoria profunda de sanidade da base v1 (pacote-v1.json).

Só mede e lista anomalias; não altera o pacote. Correção só entra no
gerador com regra registrada quando o erro é demonstrável.
"""
import json, collections, statistics, math, unicodedata, re, sys
from pathlib import Path

BASE = Path(__file__).resolve().parent.parent
pkg = json.loads((BASE / "dados/pacote-v1.json").read_text())
players, clubs, leagues = pkg["players"], pkg["clubs"], pkg["leagues"]
club = {c["id"]: c for c in clubs}
league = {l["id"]: l for l in leagues}
by_club = collections.defaultdict(list)
for p in players:
    if p["clubId"]:
        by_club[p["clubId"]].append(p)
free = [p for p in players if not p["clubId"]]

def norm(s):
    return re.sub(r"[^a-z0-9 ]", "", unicodedata.normalize("NFKD", s.lower()).encode("ascii", "ignore").decode()).strip()

def q(vals, ps=(0, .1, .25, .5, .75, .9, .99, 1)):
    vals = sorted(vals); n = len(vals)
    return {f"p{int(p*100)}": vals[min(n-1, int(p*n))] for p in ps}

out = {}
anom = collections.defaultdict(list)
def flag(kind, p, detail):
    anom[kind].append({"id": p["id"], "name": p["name"], "club": p["clubId"], "detail": detail})

# Distribuições
out["totais"] = {"clubes": len(clubs), "jogadores": len(players), "agentesLivres": len(free)}
out["posicoes"] = dict(collections.Counter(p["primaryPosition"] for p in players).most_common())
out["posicoesSecundarias"] = dict(collections.Counter(s for p in players for s in p["secondaryPositions"]).most_common())
out["porLiga"] = {}
for l in leagues:
    ps = [p for c in l["clubIds"] for p in by_club[c]]
    out["porLiga"][l["id"]] = {
        "clubes": len(l["clubIds"]), "jogadores": len(ps),
        "overallMedio": round(statistics.mean(p["overall"] for p in ps), 2),
        "overallTop": max(p["overall"] for p in ps),
        "idadeMedia": round(statistics.mean(p["age"] for p in ps), 2),
        "folhaSemanalMediaClube": round(statistics.mean(sum(x["weeklyWageEur"] for x in by_club[c]) for c in l["clubIds"])),
    }
out["idade"] = q([p["age"] for p in players])
out["overall"] = q([p["overall"] for p in players])
out["potential"] = q([p["potential"] for p in players])
out["valorEur"] = q([p["marketValueEur"] for p in players])
out["salarioSemanalEur"] = q([p["weeklyWageEur"] for p in players])
out["alturaCm"] = q([p["heightCm"] for p in players])
out["pesoKg"] = q([p["weightKg"] for p in players])
out["nacionalidades"] = len({p["nationality"] for p in players})
out["topNacionalidades"] = dict(collections.Counter(p["nationality"] for p in players).most_common(12))
out["pePreferido"] = dict(collections.Counter(p["preferredFoot"] for p in players))

# Idade x overall x potential
for p in players:
    if p["potential"] < p["overall"]:
        flag("potentialMenorOverall", p, f'{p["age"]}a ov{p["overall"]} pot{p["potential"]}')
    if p["age"] >= 32 and p["potential"] > p["overall"] + 1:
        flag("veteranoPotentialAlto", p, f'{p["age"]}a ov{p["overall"]} pot{p["potential"]}')
    if p["age"] <= 19 and p["overall"] >= 82:
        flag("jovemOverallElite", p, f'{p["age"]}a ov{p["overall"]} pot{p["potential"]}')
    if p["age"] <= 17 and p["overall"] >= 75:
        flag("menorOverallAlto", p, f'{p["age"]}a ov{p["overall"]}')
    if p["age"] >= 38:
        flag("idade38mais", p, f'{p["age"]}a ov{p["overall"]}')
    if p["age"] < 15 or p["age"] > 46:
        flag("idadeForaFaixa", p, str(p["age"]))

# Salário x valor x overall: regressão log simples por banda de overall
for lo in range(55, 95, 5):
    band = [p for p in players if lo <= p["overall"] < lo+5]
    if band:
        out.setdefault("bandasOverall", {})[f"{lo}-{lo+4}"] = {
            "n": len(band),
            "valorMediano": int(statistics.median(p["marketValueEur"] for p in band)),
            "salarioMediano": int(statistics.median(p["weeklyWageEur"] for p in band)),
        }
for p in players:
    # salário anual > valor de mercado (só relevante acima de overall 70)
    if p["overall"] >= 70 and p["weeklyWageEur"] * 52 > p["marketValueEur"] * 1.5 and p["marketValueEur"] > 0:
        flag("salarioAnualMuitoAcimaValor", p, f'ov{p["overall"]} valor {p["marketValueEur"]} sal/sem {p["weeklyWageEur"]}')
    if p["overall"] >= 85 and p["marketValueEur"] < 20_000_000:
        flag("eliteValorBaixo", p, f'ov{p["overall"]} valor {p["marketValueEur"]}')
    if p["overall"] <= 70 and p["marketValueEur"] > 30_000_000:
        flag("fracoValorAlto", p, f'{p["age"]}a ov{p["overall"]} pot{p["potential"]} valor {p["marketValueEur"]}')
    if p["weeklyWageEur"] <= 0 or p["marketValueEur"] < 0:
        flag("dinheiroInvalido", p, f'valor {p["marketValueEur"]} sal {p["weeklyWageEur"]}')

# Altura/peso/IMC
for p in players:
    bmi = p["weightKg"] / (p["heightCm"]/100) ** 2
    if p["heightCm"] < 155 or p["heightCm"] > 208:
        flag("alturaExtrema", p, f'{p["heightCm"]}cm {p["primaryPosition"]}')
    if bmi < 17 or bmi > 30:
        flag("imcExtremo", p, f'{p["heightCm"]}cm {p["weightKg"]}kg imc {bmi:.1f}')
    if p["primaryPosition"] == "GK" and p["heightCm"] < 175:
        flag("goleiroBaixo", p, f'{p["heightCm"]}cm ov{p["overall"]}')

# Contrato
out["contratoAnos"] = dict(sorted(collections.Counter(p["contractYearsRemaining"] for p in players).items()))
for p in players:
    if p["contractYearsRemaining"] < 0 or p["contractYearsRemaining"] > 7:
        flag("contratoForaFaixa", p, str(p["contractYearsRemaining"]))
    if p["clubId"] and p["contractYearsRemaining"] == 0:
        flag("contratadoSemContrato", p, "0 anos restantes com clube")

# Nome duplicado mesmo clube / mesma pessoa em dois clubes
for cid, ps in by_club.items():
    names = collections.Counter(norm(p["name"]) for p in ps)
    for n, c in names.items():
        if c > 1:
            for p in ps:
                if norm(p["name"]) == n:
                    flag("nomeDuplicadoMesmoClube", p, n)
global_names = collections.defaultdict(list)
for p in players:
    global_names[(norm(p["name"]), p["age"], p["nationality"])].append(p)
for k, ps in global_names.items():
    if len(ps) > 1 and len({p["clubId"] for p in ps}) > 1:
        for p in ps:
            flag("possivelMesmaPessoaDoisClubes", p, f"{k} clubes {[x['clubId'] for x in ps]}")

# Cobertura de posição por clube para um XI 4-3-3
LINES = {"GK": ["GK"], "DEF": ["LB","LCB","RCB","RB","CB","LWB","RWB"],
         "MID": ["CDM","DM","CM","LCM","RCM","CAM","AM","LM","RM"],
         "ATT": ["LW","RW","ST","CF","SS"]}
def can(p, line):
    poss = [p["primaryPosition"]] + p["secondaryPositions"]
    return any(x in LINES[line] for x in poss)
club_rows = []
for c in clubs:
    ps = by_club[c["id"]]
    gks = [p for p in ps if p["primaryPosition"] == "GK"]
    cov = {line: sum(1 for p in ps if can(p, line)) for line in LINES}
    # XI provável: melhor por vaga 4-3-3 simplificado
    used, xi = set(), []
    for line, n in [("GK",1),("DEF",4),("MID",3),("ATT",3)]:
        cand = sorted([p for p in ps if can(p, line) and p["id"] not in used],
                      key=lambda p: -p["overall"])[:n]
        xi += cand; used |= {p["id"] for p in cand}
    xi_ov = round(statistics.mean(p["overall"] for p in xi), 2) if xi else 0
    club_rows.append({"id": c["id"], "liga": c["leagueId"], "elenco": len(ps),
                      "goleiros": len(gks), "cobertura": cov, "xiOverall": xi_ov,
                      "reputacao": c["reputation"], "deltaXiReputacao": round(xi_ov - c["reputation"], 2),
                      "folhaSemanal": sum(p["weeklyWageEur"] for p in ps),
                      "orcamentoFolha": c["weeklyWageBudgetEur"]})
    if len(gks) < 2:
        anom["clubePoucosGoleiros"].append({"id": c["id"], "name": c["name"], "club": c["id"], "detail": f"{len(gks)} goleiros, elenco {len(ps)}"})
    for line, need in [("GK",1),("DEF",4),("MID",3),("ATT",3)]:
        if cov[line] < need:
            anom["clubeSemCoberturaXI"].append({"id": c["id"], "name": c["name"], "club": c["id"], "detail": f"{line} cobertura {cov[line]} < {need}"})
    if len(xi) < 11:
        anom["clubeSemXI"].append({"id": c["id"], "name": c["name"], "club": c["id"], "detail": f"XI montável {len(xi)}"})
    if abs(xi_ov - c["reputation"]) >= 10:
        anom["xiMuitoLongeReputacao"].append({"id": c["id"], "name": c["name"], "club": c["id"], "detail": f"XI {xi_ov} vs reputação {c['reputation']}"})
    if c["weeklyWageBudgetEur"] and sum(p["weeklyWageEur"] for p in ps) > c["weeklyWageBudgetEur"] * 1.5:
        anom["folhaMuitoAcimaOrcamento"].append({"id": c["id"], "name": c["name"], "club": c["id"],
            "detail": f'folha {sum(p["weeklyWageEur"] for p in ps)} vs orçamento {c["weeklyWageBudgetEur"]}'})

out["clubes"] = {
    "elenco": q([r["elenco"] for r in club_rows]),
    "goleiros": dict(sorted(collections.Counter(r["goleiros"] for r in club_rows).items())),
    "xiOverall": q([r["xiOverall"] for r in club_rows]),
    "deltaXiReputacao": q([r["deltaXiReputacao"] for r in club_rows]),
    "maioresDeltaXi": sorted(club_rows, key=lambda r: -r["deltaXiReputacao"])[:8],
    "menoresDeltaXi": sorted(club_rows, key=lambda r: r["deltaXiReputacao"])[:8],
}
# Correlação XI x reputação
xs = [r["reputacao"] for r in club_rows]; ys = [r["xiOverall"] for r in club_rows]
mx, my = statistics.mean(xs), statistics.mean(ys)
out["clubes"]["correlacaoXiReputacao"] = round(
    sum((x-mx)*(y-my) for x, y in zip(xs, ys)) /
    math.sqrt(sum((x-mx)**2 for x in xs) * sum((y-my)**2 for y in ys)), 3)

out["anomalias"] = {k: {"n": len(v), "exemplos": v[:12]} for k, v in sorted(anom.items())}
(BASE / "dados/auditoria-sanidade-v1.json").write_text(json.dumps(out, ensure_ascii=False, indent=1))
print(json.dumps({k: out[k] for k in ("totais","posicoes","porLiga","bandasOverall")}, ensure_ascii=False, indent=1))
print("clubes:", json.dumps(out["clubes"], ensure_ascii=False)[:1200])
for k, v in out["anomalias"].items():
    print(k, v["n"], [e["name"]+":"+e["detail"] for e in v["exemplos"][:5]])
