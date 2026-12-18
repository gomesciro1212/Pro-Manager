#!/usr/bin/env python3
"""Réplica analítica do pedido salarial (MarketEngine.playerDecision) sobre a base v1.

Não existe função "pedido" no núcleo: o jogador aceita/recusa por score sobre
a razão salário ofertado/atual. Aqui derivamos, para cada jogador, a razão
mínima que aceita (o pedido implícito) em renovação e em contratação.

Premissas declaradas (nascimento da carreira):
- Moral inicial 50 (default de PlayerCareerState); sem desempenho ainda.
- Papel inicial pela hierarquia de overall do elenco (KEY top3, FIRST top14,
  ROT top20, YOUTH <=18 fora disso, senão BACKUP) — mesma da réplica de preços.
- Renovação: oferta de 3 anos (sem bônus de duração >=4 nem penalidade de 1 ano
  para jovem); variante 4 anos também medida.
- Contratação: comprador = clube mediano de orçamento de transferência da
  própria liga do jogador; oferta da IA = max(1,12 x atual, atual + €5 mil),
  como em planAiMarket; papel projetado pela regra do núcleo (rank no elenco
  do comprador); reputações derivadas do pacote.
- Margem salarial do clube = weeklyWageBudgetEur - folha de jogadores
  (bruta; a folha de comissão, ~€29 mil/sem na mediana, sai dela no jogo).
Salário da fonte nunca é alterado aqui.
"""
import json, statistics, collections, pathlib

BASE = pathlib.Path(__file__).resolve().parent.parent / "dados" / "pacote-v1.json"
d = json.load(open(BASE))
players, clubs, leagues = d["players"], {c["id"]: c for c in d["clubs"]}, d["leagues"]
league_of = {cid: l["id"] for l in leagues for cid in l["clubIds"]}
league_name = {l["id"]: l["name"] for l in leagues}
SEASON = 2026
ROLE_ORD = {"KEY": 0, "FIRST": 1, "ROT": 2, "BACKUP": 3, "YOUTH": 4}

by_club = collections.defaultdict(list)
for p in players:
    if p["clubId"]:
        by_club[p["clubId"]].append(p)
role = {}
for cid, squad in by_club.items():
    for i, p in enumerate(sorted(squad, key=lambda x: -x["overall"]), 1):
        role[p["id"]] = ("KEY" if i <= 3 else "FIRST" if i <= 14 else "ROT" if i <= 20
                         else "YOUTH" if p["age"] <= 18 else "BACKUP")
bill = {cid: sum(p["weeklyWageEur"] for p in s) for cid, s in by_club.items()}
margin = {cid: clubs[cid]["weeklyWageBudgetEur"] - bill[cid] for cid in by_club}
top3avg = {cid: statistics.mean(sorted((p["overall"] for p in s), reverse=True)[:3])
           for cid, s in by_club.items()}

def ratio_score(r):
    return (6 if r >= 2.25 else 5 if r >= 1.75 else 4 if r >= 1.40 else 3 if r >= 1.25
            else 2 if r >= 1.10 else 1 if r >= 1.00 else 0 if r >= 0.90 else -2 if r >= 0.80 else -4)

def renewal_accepts(p, r, years=3, morale=50):
    score = ratio_score(r)
    if morale < 35: score -= 2
    if morale > 65: score += 1
    if p["overall"] >= top3avg[p["clubId"]] - 1.0 and r < 1.10: score -= 2
    leverage = role[p["id"]] == "KEY" or (p["age"] <= 23 and
        (p["potential"] >= 85 or p["potential"] >= p["overall"] + 6))
    if leverage and r < 1.10: score -= 2
    years_left = p["contractUntilSeasonYear"] - SEASON
    if years_left <= 1 and p["age"] <= 28 and r < 1.20 and role[p["id"]] == "KEY": score -= 1
    if years >= 4 and (p["age"] >= 30 or r >= 1.0): score += 1
    if years == 1 and p["age"] <= 27: score -= 1
    return score >= 1

def min_ratio(fn):
    for r in (0.80, 0.90, 1.00, 1.10, 1.20, 1.25, 1.40, 1.75, 2.25):
        if fn(r):
            return r
    return None  # nem 1,25 aceita (só com moral muito baixa)

contracted = [p for p in players if p["clubId"]]
for p in contracted:
    p["_renew"] = min_ratio(lambda r: renewal_accepts(p, r))
    p["_renew4"] = min_ratio(lambda r: renewal_accepts(p, r, years=4))
    p["_inc"] = (p["_renew"] - 1.0) * p["weeklyWageEur"] if p["_renew"] else None

def med(vals):
    return statistics.median(vals) if vals else float("nan")

print("== Pedido implícito de renovação (razão mínima aceita, oferta 3 anos) ==")
dist = collections.Counter(p["_renew"] for p in contracted)
for r in sorted(dist, key=lambda x: (x is None, x)):
    print(f"  razão {r}: {dist[r]} jogadores ({dist[r]/len(contracted):.1%})")
print("com oferta de 4 anos, razão <=1,00:", sum(p["_renew4"] <= 1.0 for p in contracted),
      "de", len(contracted))

print("\n== Por papel / idade / overall: mediana da razão e do aumento semanal pedido ==")
def show(label, group):
    if group:
        print(f"  {label}: n={len(group)} razão med={med([p['_renew'] for p in group]):.2f} "
              f"aumento med=€{med([p['_inc'] for p in group])/1000:.0f}k/sem "
              f"p90=€{sorted(p['_inc'] for p in group)[int(len(group)*0.9)]/1000:.0f}k/sem")
for rl in ("KEY", "FIRST", "ROT", "BACKUP", "YOUTH"):
    show(rl, [p for p in contracted if role[p["id"]] == rl])
for lo, hi in [(15, 21), (22, 24), (25, 28), (29, 30), (31, 33), (34, 50)]:
    show(f"{lo}-{hi} anos", [p for p in contracted if lo <= p["age"] <= hi])
for lo, hi in [(58, 69), (70, 74), (75, 79), (80, 84), (85, 92)]:
    show(f"OVR {lo}-{hi}", [p for p in contracted if lo <= p["overall"] <= hi])
show("jovem elite <=21 pot>=85", [p for p in contracted if p["age"] <= 21 and p["potential"] >= 85])
show("veterano >=34 OVR>=78", [p for p in contracted if p["age"] >= 34 and p["overall"] >= 78])

print("\n== Titulares (KEY+FIRST) cuja renovação individual não cabe na margem bruta do clube ==")
starters = [p for p in contracted if role[p["id"]] in ("KEY", "FIRST")]
imposs = [p for p in starters if p["_inc"] > margin[p["clubId"]]]
print(f"  {len(imposs)} de {len(starters)} titulares ({len(imposs)/len(starters):.1%})")
for lid in [l["id"] for l in leagues]:
    g = [p for p in starters if league_of[p["clubId"]] == lid]
    gi = [p for p in imposs if league_of[p["clubId"]] == lid]
    print(f"  {league_name[lid]}: {len(gi)}/{len(g)} titulares impossíveis; "
          f"margem mediana €{med([margin[c] for c in by_club if league_of[c]==lid])/1000:.0f}k/sem")
print("  exemplos:", ", ".join(
    f"{p['name']} ({clubs[p['clubId']]['shortName']}, pede +€{p['_inc']/1000:.0f}k, margem €{margin[p['clubId']]/1000:.0f}k)"
    for p in sorted(imposs, key=lambda p: -(p["_inc"] - margin[p["clubId"]]))[:5]))

print("\n== Renovar o XI titular inteiro (top11) de uma vez vs margem ==")
over = 0
for cid, squad in by_club.items():
    xi = sorted(squad, key=lambda x: -x["overall"])[:11]
    if sum(p["_inc"] for p in xi) > margin[cid]:
        over += 1
print(f"  clubes onde o aumento somado do top11 passa da margem bruta: {over}/170")
ratios_xi = []
for cid, squad in by_club.items():
    xi = sorted(squad, key=lambda x: -x["overall"])[:11]
    if margin[cid] > 0:
        ratios_xi.append(sum(p["_inc"] for p in xi) / margin[cid])
print(f"  aumento do top11 / margem: mediana {med(ratios_xi):.2f}x")

# --- Contratação: comprador mediano da liga, oferta da IA ---
median_buyer = {}
for l in leagues:
    cs = sorted(l["clubIds"], key=lambda c: clubs[c]["transferBudgetEur"])
    median_buyer[l["id"]] = cs[len(cs) // 2]

def projected_role(buyer, p):
    rank = sum(1 for q in by_club[buyer] if q["overall"] > p["overall"])
    return "KEY" if rank <= 2 else "FIRST" if rank <= 10 else "ROT" if rank <= 17 else \
        "YOUTH" if p["age"] <= 21 else "BACKUP"

def hire_accepts(p, buyer, wage, years=3, morale=50):
    cur = p["weeklyWageEur"]
    r = 2.0 if cur <= 0 else wage / cur
    score = ratio_score(r)
    delta = ROLE_ORD[role[p["id"]]] - ROLE_ORD[projected_role(buyer, p)]
    score += 2 if delta > 0 else 1 if delta == 0 else -1 if delta == -1 else -3
    rd = clubs[buyer]["reputation"] - clubs[p["clubId"]]["reputation"]
    score += 2 if rd >= 15 else 1 if rd >= 5 else -2 if rd <= -15 else -1 if rd <= -5 else 0
    if morale < 35: score += 2
    if morale > 75 and r < 1.25: score -= 1
    if years >= 4 and (p["age"] >= 30 or r >= 1.0): score += 1
    if years == 1 and p["age"] <= 27: score -= 1
    return score >= 1

print("\n== Contratação pelo clube mediano da liga (oferta IA = max(1,12x, +€5k)) ==")
for lid in [l["id"] for l in leagues]:
    buyer = median_buyer[lid]
    g = [p for p in contracted if league_of[p["clubId"]] == lid and p["clubId"] != buyer]
    offer = lambda p: max(int(p["weeklyWageEur"] * 1.12), p["weeklyWageEur"] + 5000)
    acc = [p for p in g if hire_accepts(p, buyer, offer(p))]
    afford = [p for p in acc if offer(p) <= margin[buyer]]
    acc80 = [p for p in acc if p["overall"] >= 80]
    afford80 = [p for p in afford if p["overall"] >= 80]
    print(f"  {league_name[lid]} (comprador {clubs[buyer]['shortName']}, margem €{margin[buyer]/1000:.0f}k/sem): "
          f"aceitam {len(acc)}/{len(g)}, cabem na margem {len(afford)}; "
          f"OVR>=80 aceitam {len(acc80)}, cabem {len(afford80)}")

print("\n== Quem a oferta padrão da IA não convence (mundo, comprador mediano da liga) ==")
refuse = []
for p in contracted:
    buyer = median_buyer[league_of[p["clubId"]]]
    if p["clubId"] == buyer:
        continue
    offer = max(int(p["weeklyWageEur"] * 1.12), p["weeklyWageEur"] + 5000)
    if not hire_accepts(p, buyer, offer):
        refuse.append(p)
print(f"  recusam {len(refuse)} de {len(contracted)}; por papel:",
      dict(collections.Counter(role[p['id']] for p in refuse)))
# razão mínima para contratar esses, em degraus do score
need = collections.Counter()
for p in refuse:
    buyer = median_buyer[league_of[p["clubId"]]]
    r = min_ratio(lambda r, p=p, buyer=buyer: hire_accepts(p, buyer, p["weeklyWageEur"] * r))
    need[r] += 1
print("  razão mínima que convenceria os que recusam:", dict(sorted(need.items(), key=lambda kv: (kv[0] is None, kv[0]))))
