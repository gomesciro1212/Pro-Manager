#!/usr/bin/env python3
"""Mede a economia anual esperada por liga a partir do pacote v1.

Réplica declarada das fórmulas iniciais do núcleo (forma neutra,
especialidade geral da comissão, sem jitter): patrocínio/folha/operação
do pacote × 52, bilheteria dos jogos em casa da fase regular (mais a
fase de grupos do Estadual para o Brasileirão), prêmio da posição
mediana, comissão inicial estimada e academia sem o salário do diretor
(que já está na comissão). Não altera nada; os prêmios são lidos de
PrizePolicies.kt para a medição acompanhar a calibração vigente.
"""
import collections
import json
import re
import statistics
from pathlib import Path

BASE = Path(__file__).resolve().parent.parent
pkg = json.loads((BASE / "dados/pacote-v1.json").read_text())
prize_src = (BASE / "repo/core/src/main/kotlin/com/kaiser/promanager/core/"
             "finance/PrizePolicies.kt").read_text()

LEAGUE_CONST = {
    "premier_league": "PREMIER_LEAGUE", "championship": "CHAMPIONSHIP",
    "la_liga": "LA_LIGA", "bundesliga": "BUNDESLIGA",
    "serie_a": "SERIE_A", "ligue_1": "LIGUE_1",
    "brasileirao": "BRASILEIRAO", "mls": "MLS",
}


def policy(const):
    m = re.search(
        rf"{const}\.id to CompetitionPrizePolicy\(\s*"
        r"basePrizeEur = ([\d_]+)L,\s*positionStepEur = ([\d_]+)L,\s*"
        r"championBonusEur = ([\d_]+)L", prize_src)
    return tuple(int(x.replace("_", "")) for x in m.groups())


ESTADUAL = tuple(int(x.replace("_", "")) for x in re.search(
    r"val estadual = CompetitionPrizePolicy\(\s*basePrizeEur = ([\d_]+)L,\s*"
    r"positionStepEur = ([\d_]+)L,\s*championBonusEur = ([\d_]+)L",
    prize_src).groups())


def quantile(vals, p):
    vals = sorted(vals)
    pos = p * (len(vals) - 1)
    lo = int(pos)
    hi = min(lo + 1, len(vals) - 1)
    return vals[lo] + (vals[hi] - vals[lo]) * (pos - lo)


def staff_wage(role_base, quality):
    raw = role_base * (quality * quality * 1000 // 3600) // 1000
    return max(250, (raw + 25) // 50 * 50)


SCOUT_LEVEL_WAGE = [600, 1200, 2200, 3600, 5500]


def commission_weekly(rep, academy_level, facilities):
    assistant = min(100, 32 + rep * 55 // 100 + facilities * 2)
    fitness = min(100, 30 + rep * 50 // 100 + facilities * 2)
    medical = 30 + rep * 55 // 100
    gk = 28 + rep * 55 // 100
    director = min(100, 30 + rep * 55 // 100 + academy_level * 2)
    total = (staff_wage(4500, assistant) + staff_wage(2600, fitness) +
             staff_wage(3000, medical) + staff_wage(1900, gk) +
             staff_wage(3000, director))
    level = 4 if rep >= 85 else 3 if rep >= 70 else 2 if rep >= 55 else 1
    count = level  # 4/3/2/1 olheiros na mesma faixa da reputação
    for i in range(count):
        scout_level = level if i == 0 else max(1, level - 1)
        total += SCOUT_LEVEL_WAGE[scout_level - 1] * 1100 // 1000  # WORLD
    return total


def academy_weekly(rep, level):
    base = {1: 2000, 2: 5000, 3: 12000, 4: 28000, 5: 60000}[level]
    investment = base * (50 + rep) // 100
    return investment + level * level * 400


by_club = collections.defaultdict(list)
for p in pkg["players"]:
    if p["clubId"]:
        by_club[p["clubId"]].append(p)
club = {c["id"]: c for c in pkg["clubs"]}

rows = []
for league in pkg["leagues"]:
    lid, ids = league["id"], league["clubIds"]
    n = len(ids)
    base, step, bonus = policy(LEAGUE_CONST[lid])
    median_prize = base + (n - 1) / 2 * step
    champion_prize = base + (n - 1) * step + bonus
    home = 17 if lid == "mls" else n - 1
    if lid == "brasileirao":
        home += 2.5  # grupos do Estadual, turno único de 6
        median_prize += ESTADUAL[0] + 2.5 * ESTADUAL[1]
        champion_prize += ESTADUAL[0] + 5 * ESTADUAL[1] + ESTADUAL[2]
    for cid in ids:
        c = club[cid]
        rep = c["reputation"]
        facilities = (5 if rep >= 80 else 4 if rep >= 68 else
                      3 if rep >= 54 else 2 if rep >= 40 else 1)
        capacity = c["stadiumCapacity"] or 12000
        price = c["ticketPriceEur"] or (8 + rep // 3)
        occupancy = min(0.98, max(0.25, 0.50 + rep * 0.004))
        tickets = int(capacity * occupancy) * price * home
        wage = sum(p["weeklyWageEur"] for p in by_club[cid])
        commission = commission_weekly(rep, c["academyLevel"], facilities)
        academy = academy_weekly(rep, c["academyLevel"])
        sponsor = c["sponsorWeeklyIncomeEur"] * 52
        costs = (wage + commission + academy +
                 c["operatingCostWeeklyEur"]) * 52
        result = sponsor + tickets + median_prize - costs
        rows.append({
            "league": lid, "club": cid, "sponsor": sponsor,
            "tickets": tickets, "prize": median_prize,
            "wage": wage * 52, "commission": commission * 52,
            "academy": academy * 52,
            "operating": c["operatingCostWeeklyEur"] * 52,
            "result": result,
            "championResult": result - median_prize + champion_prize,
            "pool": n * base + step * n * (n - 1) / 2 + bonus,
        })

print(f"{'liga':<16}{'Q1':>9}{'mediana':>9}{'Q3':>9}{'neg':>6}"
      f"{'camp.med':>10}{'pool':>9}  (milhões de €/ano)")
for league in pkg["leagues"]:
    lid = league["id"]
    rs = [r for r in rows if r["league"] == lid]
    res = [r["result"] for r in rs]
    print(f"{lid:<16}{quantile(res,.25)/1e6:9.1f}"
          f"{statistics.median(res)/1e6:9.1f}{quantile(res,.75)/1e6:9.1f}"
          f"{sum(r<0 for r in res):4}/{len(rs):<3}"
          f"{statistics.median([r['championResult'] for r in rs])/1e6:9.1f}"
          f"{rs[0]['pool']/1e6:9.1f}")
print()
print("componentes do clube mediano por liga (milhões de €/ano):")
print(f"{'liga':<16}{'patroc':>8}{'bilhet':>8}{'prêmio':>8}{'folha':>8}"
      f"{'comiss':>8}{'academ':>8}{'operaç':>8}{'result':>8}")
for league in pkg["leagues"]:
    lid = league["id"]
    rs = [r for r in rows if r["league"] == lid]
    med = {k: statistics.median([r[k] for r in rs]) / 1e6 for k in
           ("sponsor", "tickets", "prize", "wage", "commission",
            "academy", "operating", "result")}
    print(f"{lid:<16}" + "".join(f"{med[k]:8.1f}" for k in
          ("sponsor", "tickets", "prize", "wage", "commission",
           "academy", "operating", "result")))
all_res = [r["result"] for r in rows]
print(f"\nmundo: mediana €{statistics.median(all_res)/1e6:.1f} mi, "
      f"{sum(r<0 for r in all_res)}/170 negativos, "
      f"soma €{sum(all_res)/1e6:.0f} mi/ano")
