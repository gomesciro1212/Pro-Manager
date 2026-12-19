#!/usr/bin/env python3
"""Réplica analítica de PlayerValuation.kt sobre a base v1.

Premissas declaradas (nascimento da carreira):
- seasonYear=2026 (pacote 2026/27); contrato do pacote.
- Vendedor saudável, ninguém listado, sem desempenho de temporada ainda.
- Papel inicial pela hierarquia de overall do elenco (regra da criação).
- Preço pedido "neutro" sem comprador; comprável usa o clube mediano de
  orçamento de cada liga como comprador (necessidade + nível incluídos).
Valor da fonte (marketValueEur) nunca é alterado aqui.
"""
import json, math, statistics, collections, pathlib

BASE = pathlib.Path(__file__).resolve().parent.parent / "dados" / "pacote-v1.json"
d = json.load(open(BASE))
players, clubs, leagues = d["players"], {c["id"]: c for c in d["clubs"]}, d["leagues"]
league_of = {cid: l["id"] for l in leagues for cid in l["clubIds"]}
SEASON = 2026

def age_factor(a):
    return (0.80 if a<=18 else 0.88 if a==19 else 0.95 if a==20 else 1.02 if a==21
            else 1.08 if a<=23 else 1.12 if a<=28 else 1.05 if a==29 else 0.95 if a==30
            else 0.82 if a==31 else 0.68 if a==32 else 0.55 if a==33 else 0.43 if a==34
            else 0.34 if a==35 else 0.27 if a==36 else 0.21 if a==37 else 0.16)

POS = {"GK":0.75,"RB":0.92,"LB":0.92,"RWB":0.92,"LWB":0.92,"CB":0.95,"DM":0.98,
       "CM":1.00,"RM":1.02,"LM":1.02,"AM":1.05,"RW":1.08,"LW":1.08,"CF":1.12,"ST":1.15}

def round_money(v):
    step = 50_000 if v >= 10_000_000 else 10_000
    return math.floor(v/step + 0.5) * step

# papel inicial por hierarquia no clube
role = {}
by_club = collections.defaultdict(list)
for p in players:
    if p["clubId"]: by_club[p["clubId"]].append(p)
for cid, squad in by_club.items():
    for i, p in enumerate(sorted(squad, key=lambda x: -x["overall"]), 1):
        role[p["id"]] = ("KEY" if i<=3 else "FIRST" if i<=14 else "ROT" if i<=20
                         else "YOUTH" if p["age"]<=18 else "BACKUP")
ASK = {"KEY":1.30, "FIRST":1.12, "ROT":1.05, "BACKUP":0.95, "YOUTH":0.95}  # KEY saudável +0,05

# escassez: comparáveis na mesma posição com overall >= o-2
pos_overalls = collections.defaultdict(list)
for p in players: pos_overalls[p["primaryPosition"]].append(p["overall"])
for v in pos_overalls.values(): v.sort()
import bisect
def scarcity(p):
    lst = pos_overalls[p["primaryPosition"]]
    comp = len(lst) - bisect.bisect_left(lst, p["overall"]-2) - 1
    return (1.18 if comp<=5 else 1.10 if comp<=15 else 1.04 if comp<=30
            else 1.00 if comp<=60 else 0.94)

def value(p, buyer=None):
    curve = 250_000 * math.exp((p["overall"]-55)*0.16)
    v = math.sqrt(curve*p["marketValueEur"]) if p["marketValueEur"]>0 else curve
    up = max(0, p["potential"]-p["overall"])
    if up>0 and p["age"]<=27:
        w = 1.0 if p["age"]<=21 else 0.7 if p["age"]<=24 else 0.4
        v *= 1 + min(0.30, up*0.02)*w
    v *= age_factor(p["age"])
    if p["clubId"]:
        yl = p["contractUntilSeasonYear"]-SEASON
        v *= 1.05 if yl>=4 else 1.00 if yl==3 else 0.88 if yl==2 else 0.65 if yl==1 else 0.35 if yl==0 else 0.15
    v *= POS[p["primaryPosition"]] * scarcity(p)
    if buyer and buyer != p["clubId"]:
        squad = by_club[buyer]
        at = [q for q in squad if q["primaryPosition"]==p["primaryPosition"]]
        need = 1.15 if len(at)<=1 else 1.07 if len(at)==2 else 0.95 if len(at)>=4 else 1.00
        if at:
            best = max(q["overall"] for q in at)
            if p["overall"] >= best+3: need += 0.10
            elif p["overall"] <= best-5: need -= 0.08
        v *= min(1.30, max(0.85, need))
        top = sorted((q["overall"] for q in squad), reverse=True)[:18]
        lvl = sum(top)/len(top) if top else 65
        v *= 1.12 if lvl>=82 else 1.06 if lvl>=78 else 1.00 if lvl>=74 else 0.95 if lvl>=70 else 0.90
    if v > 60_000_000: v = 60_000_000 + (v-60_000_000)*0.55  # compressão de elite
    return max(25_000, round_money(v))

def asking(p, buyer=None):
    if not p["clubId"]: return 0
    return max(25_000, round_money(value(p, buyer)*ASK[role[p["id"]]]))

for p in players:
    p["_value"], p["_ask"] = value(p), asking(p)
contracted = [p for p in players if p["clubId"]]

def q(vals, ps=(10,25,50,75,90,99)):
    vals = sorted(vals); return {p: vals[min(len(vals)-1, int(len(vals)*p/100))] for p in ps}
def M(x): return f"€{x/1e6:.2f}M"

print("== Preço pedido neutro (contratados) por faixa de overall ==")
for lo,hi in [(50,64),(65,69),(70,74),(75,79),(80,84),(85,87),(88,92)]:
    g=[p for p in contracted if lo<=p["overall"]<=hi]
    if g: print(f"OVR {lo}-{hi}: n={len(g)} mediana={M(statistics.median(p['_ask'] for p in g))} p90={M(q([p['_ask'] for p in g])[90])} max={M(max(p['_ask'] for p in g))}")

print("\n== Por idade (mediana do pedido, overall>=70) ==")
for lo,hi in [(15,18),(19,21),(22,24),(25,28),(29,30),(31,33),(34,50)]:
    g=[p for p in contracted if lo<=p["age"]<=hi and p["overall"]>=70]
    if g: print(f"{lo}-{hi} anos: n={len(g)} mediana={M(statistics.median(p['_ask'] for p in g))}")

print("\n== Por contrato restante (mediana, overall>=75) ==")
for yl in sorted({p['contractUntilSeasonYear']-SEASON for p in contracted}):
    g=[p for p in contracted if p["contractUntilSeasonYear"]-SEASON==yl and p["overall"]>=75]
    if g: print(f"{yl} ano(s): n={len(g)} mediana={M(statistics.median(p['_ask'] for p in g))}")

print("\n== Pedido x valor da fonte (contratados com valor>0) ==")
ratios=[p["_ask"]/p["marketValueEur"] for p in contracted if p["marketValueEur"]>0]
print({k: round(v,2) for k,v in q(ratios).items()})
print("pedido < 50% da fonte:", sum(r<0.5 for r in ratios), "| > 200%:", sum(r>2 for r in ratios), "| total", len(ratios))

print("\n== Top 10 pedidos e jovens de elite / veteranos ==")
for p in sorted(contracted, key=lambda x:-x["_ask"])[:10]:
    print(f"{p['name']} ({clubs[p['clubId']]['shortName']}, {p['age']}a, OVR {p['overall']}/{p['potential']}) pedido={M(p['_ask'])} fonte={M(p['marketValueEur'])}")
elite=[p for p in contracted if p["age"]<=21 and p["potential"]>=85]
print("jovens <=21 pot>=85:", len(elite), "mediana pedido", M(statistics.median(p['_ask'] for p in elite)) if elite else "-")
vet=[p for p in contracted if p["age"]>=34 and p["overall"]>=78]
print("veteranos >=34 OVR>=78:", len(vet), "mediana pedido", M(statistics.median(p['_ask'] for p in vet)) if vet else "-",
      "mediana fonte", M(statistics.median(p['marketValueEur'] for p in vet)) if vet else "-")

print("\n== Orçamento e compráveis pelo clube mediano de cada liga ==")
for l in leagues:
    budgets=sorted(clubs[c]["transferBudgetEur"] for c in l["clubIds"])
    med_club=sorted(l["clubIds"], key=lambda c: clubs[c]["transferBudgetEur"])[len(budgets)//2]
    budget=clubs[med_club]["transferBudgetEur"]
    pool=[p for p in contracted if p["clubId"]!=med_club]
    afford=[p for p in pool if asking(p, med_club)<=budget]
    afford75=[p for p in afford if p["overall"]>=75]
    afford80=[p for p in afford if p["overall"]>=80]
    own=[p for p in contracted if league_of[p["clubId"]]==l["id"]]
    print(f"{l['name']}: orçamento mediano={M(budget)} ({clubs[med_club]['name']}) min={M(budgets[0])} max={M(budgets[-1])} "
          f"| compráveis={len(afford)}/{len(pool)} ({100*len(afford)/len(pool):.0f}%) OVR>=75:{len(afford75)} OVR>=80:{len(afford80)} "
          f"| mediana pedido da liga={M(statistics.median(p['_ask'] for p in own))}")

print("\n== Folha: margem salarial inicial por liga (mediana) ==")
for l in leagues:
    margins=[]
    for c in l["clubIds"]:
        bill=sum(p["weeklyWageEur"] for p in by_club[c])
        margins.append(clubs[c]["weeklyWageBudgetEur"]-bill)
    print(f"{l['name']}: margem mediana=€{statistics.median(margins)/1000:.0f}k/sem min=€{min(margins)/1000:.0f}k clubes sem margem={sum(m<=0 for m in margins)}/{len(margins)}")
