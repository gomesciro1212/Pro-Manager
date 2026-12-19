#!/usr/bin/env python3
"""Réplica focada: objetivos de jovens e identidade da diretoria.

Antes: meta de jovens fixa por academia (900+450×nível) contra minutos
esperados pela alocação por overall (réplica da diretoria, ruído
lognormal σ=0,45); identidade 65/75 com familiaridade +2..3/jogo até
100 mantendo o preset.
Depois: meta de jovens relativa à linha de base esperada do elenco
(0,62×base + 100×academia, piso 450; superação 1,08×base + 150×academia)
e familiaridade com equilíbrio por continuidade do XI (alta 95, média 87,
baixa 78; passo 8% da distância, −2..+3/jogo) e meta relativa ao ponto
de partida (início+22, teto 82; superação +31, teto 89). Cenários de identidade: manter, trocar no
jogo 5/19/30 para preset novo (familiaridade 30) e segunda temporada
mantendo. Prova final é o harness multi-ano no CI.
"""
import collections
import json
import math
import random
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = json.loads((ROOT / "dados/pacote-v1.json").read_text())
SEED = 20261217
SEASONS = 400


def expected_youth_minutes(squad, games):
    total = games * 11 * 90
    cap = games * 90 * 0.92
    weights = [math.exp((p["overall"] - 75) / 3.5) for p in squad]
    alloc = [0.0] * len(squad)
    active = list(range(len(squad)))
    remaining = float(total)
    while active and remaining > 1:
        sw = sum(weights[i] for i in active)
        capped = [i for i in active
                  if alloc[i] + remaining * weights[i] / sw >= cap]
        if not capped:
            for i in active:
                alloc[i] += remaining * weights[i] / sw
            break
        for i in capped:
            remaining -= cap - alloc[i]
            alloc[i] = cap
            active.remove(i)
    return sum(a for a, p in zip(alloc, squad) if p["age"] <= 21)


def build_rows():
    clubs = {c["id"]: c for c in PKG["clubs"]}
    by_club = collections.defaultdict(list)
    for p in PKG["players"]:
        if p["clubId"]:
            by_club[p["clubId"]].append(p)
    rows = []
    for league in PKG["leagues"]:
        lid, ids = league["id"], league["clubIds"]
        n = len(ids)
        games = 34 if lid == "mls" else 2 * (n - 1)
        if lid == "brasileirao":
            games += 5
        for cid in ids:
            c = clubs[cid]
            youth_real = sum(p["age"] <= 20 for p in by_club[cid])
            intake = [0, 4, 5, 6, 7, 8][c["academyLevel"]]
            youth_size = min(24, youth_real + intake)
            base_target = 900 + c["academyLevel"] * 450
            old_target = (450 if youth_size == 0 else
                          base_target * 2 // 3 if youth_size < 6
                          else base_target)
            baseline = expected_youth_minutes(by_club[cid], games)
            rows.append({
                "league": lid, "club": cid, "academy": c["academyLevel"],
                "youth_size": youth_size, "games": games,
                "baseline": baseline, "old_target": old_target,
            })
    return rows


def new_youth_target(row):
    target = max(450, round(0.62 * row["baseline"] + 100 * row["academy"]))
    stretch = max(target + 450,
                  round(1.08 * row["baseline"] + 150 * row["academy"]))
    return target, stretch


def status(value, target, stretch):
    return "exceeded" if value >= stretch else "met" if value >= target else "failed"


def simulate_youth(rows):
    rng = random.Random(SEED)
    out = {}
    for label, targets in (
        ("antes", lambda r: (r["old_target"], r["old_target"] * 3 // 2)),
        ("depois", new_youth_target),
    ):
        counts = collections.Counter()
        by_academy = collections.defaultdict(collections.Counter)
        for row in rows:
            target, stretch = targets(row)
            for _ in range(SEASONS):
                value = row["baseline"] * rng.lognormvariate(0, 0.45)
                s = status(value, target, stretch)
                counts[s] += 1
                by_academy[row["academy"]][s] += 1
        total = sum(counts.values())
        out[label] = {
            "shares": {k: counts[k] / total for k in
                       ("exceeded", "met", "failed")},
            "by_academy_failed": {
                str(a): round(c["failed"] / sum(c.values()), 3)
                for a, c in sorted(by_academy.items())},
            "target_median": statistics.median(targets(r)[0] for r in rows),
        }
    return out


def familiarity_after(start, games, gain, equilibrium=95):
    f = start
    for _ in range(games):
        f = min(100, f + gain(f, equilibrium))
    return f


def old_gain(f, equilibrium=95):
    return 3  # continuidade alta; 2 sem ela — satura igual


def new_gain(f, equilibrium=95):
    # equilíbrio por continuidade do XI: alta 95, média 87, baixa 78
    return max(-2, min(3, round((equilibrium - f) * 0.08)))


def new_identity_target(start):
    target = min(82, start + 22)
    stretch = min(89, start + 31)
    if stretch <= target:
        stretch = min(100, target + 2)
    return target, stretch


def simulate_identity(rows):
    scenarios = {}
    for label, gain, targets in (
        ("antes", old_gain, lambda s: (65, 75)),
        ("depois", new_gain, new_identity_target),
    ):
        scenarios[label] = {}
        for name, switch_at, start, eq in (
            ("manter_cont_alta", None, 55, 95),
            ("manter_cont_media", None, 55, 87),
            ("manter_cont_baixa", None, 55, 78),
            ("trocar_jogo5", 5, 55, 95), ("trocar_jogo19", 19, 55, 95),
            ("trocar_jogo30", 30, 55, 95),
            ("manter_2a_temporada_media", None, 92, 87),
        ):
            counts = collections.Counter()
            finals = []
            for row in rows:
                games = row["games"]
                if switch_at is None:
                    final = familiarity_after(start, games, gain, eq)
                else:
                    final = familiarity_after(30, max(0, games - switch_at),
                                              gain, eq)
                finals.append(final)
                counts[status(final, *targets(start))] += 1
            scenarios[label][name] = {
                "final_median": statistics.median(finals),
                "shares": {k: counts[k] / len(rows) for k in
                           ("exceeded", "met", "failed")},
            }
    return scenarios


def main():
    rows = build_rows()
    result = {
        "clubs": len(rows), "seasons_per_club": SEASONS,
        "baseline_youth_minutes_p10_p50_p90": [
            round(statistics.quantiles(
                [r["baseline"] for r in rows], n=10)[i])
            for i in (0, 4, 8)],
        "youth": simulate_youth(rows),
        "identity": simulate_identity(rows),
    }
    out = ROOT / "tools/replica-objetivos-jovens-identidade-resultado.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=1))
    print(f"clubes={len(rows)} base jovens p10/p50/p90="
          f"{result['baseline_youth_minutes_p10_p50_p90']}")
    for label, y in result["youth"].items():
        s = y["shares"]
        print(f"jovens {label}: meta mediana {y['target_median']:.0f} "
              f"sup{s['exceeded']:.0%}/cum{s['met']:.0%}/fal{s['failed']:.0%} "
              f"falha por academia {y['by_academy_failed']}")
    for label, sc in result["identity"].items():
        for name, v in sc.items():
            s = v["shares"]
            print(f"identidade {label} {name}: final mediano "
                  f"{v['final_median']} sup{s['exceeded']:.0%}/"
                  f"cum{s['met']:.0%}/fal{s['failed']:.0%}")


if __name__ == "__main__":
    main()
