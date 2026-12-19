#!/usr/bin/env python3
"""Réplica analítica/Monte Carlo do processo de chances do MatchEngine.

Replica fielmente, a partir do código Kotlin:
- TacticalPresets de fábrica (model/TacticalPreset.kt);
- expectedGoals(): base mando/visitante, logModifier de preset/força,
  fadiga coletiva, estado do placar após 60' (MatchEngine.kt);
- meanChanceQuality(), chanceQualityFactor() (mistura com tetos de xG e
  de probabilidade de gol), finishingFactor do chutador sorteado por peso
  de linha/finalização e goalkeeperFactor;
- abertura compartilhada lognormal (openness);
- cartões (lambda de amarelo/vermelho), fadiga acumulada por preset e
  probabilidade de lesão por jogador;
- força por setor (strengthOf/playerScore) sobre o XI provável 4-3-3 de
  clubes reais da base v1, coesão/forma/moral/fitness neutros.

Simplificações declaradas: sem substituições, expulsão não reduz o time
na réplica (só conta o cartão), lesão não tira jogador, força em cache
por bloco de 15' aproximada pela fadiga do minuto, capitão/cobradores/
instruções fora (neutros). É ordem de grandeza para detectar dominância
de preset; calibração provada continua sendo o harness no CI.
"""
import json
import math
import os
import statistics

import numpy as np

BASE = os.path.join(os.path.dirname(__file__), "..", "dados", "pacote-v1.json")
rng = np.random.default_rng(20261217)

PRESETS = {
    "equilibrado": dict(tempo=50, pressing=50, line=50, width=50, risk=50, direct=50, counter=50),
    "pressao_alta": dict(tempo=75, pressing=90, line=80, width=65, risk=65, direct=55, counter=90),
    "posse_de_bola": dict(tempo=45, pressing=60, line=65, width=70, risk=40, direct=20, counter=65),
    "contra_ataque": dict(tempo=70, pressing=35, line=30, width=55, risk=55, direct=80, counter=25),
    "bloco_baixo": dict(tempo=35, pressing=20, line=15, width=40, risk=30, direct=70, counter=15),
}
LINE = {"GK": "GK", "RB": "DEF", "CB": "DEF", "LB": "DEF", "RWB": "DEF", "LWB": "DEF",
        "DM": "MID", "CM": "MID", "AM": "MID", "RM": "MID", "LM": "MID",
        "RW": "ATT", "LW": "ATT", "CF": "ATT", "ST": "ATT"}
SLOTS = ["GK", "RB", "CB", "CB", "LB", "DM", "CM", "AM", "RW", "ST", "LW"]


def load_clubs():
    data = json.load(open(BASE))
    by_club = {}
    for p in data["players"]:
        if p["clubId"]:
            by_club.setdefault(p["clubId"], []).append(p)
    clubs = {}
    for club in data["clubs"]:
        squad = by_club.get(club["id"], [])
        xi, used = [], set()
        for slot in SLOTS:
            def fit(p):
                if p["primaryPosition"] == slot:
                    return p["overall"]
                if slot in (p["secondaryPositions"] or []):
                    return p["overall"] - 2
                if LINE[p["primaryPosition"]] == LINE[slot]:
                    return p["overall"] - 5
                return p["overall"] - 24 if "GK" in (slot, p["primaryPosition"]) else p["overall"] - 9
            cand = max((p for p in squad if p["id"] not in used), key=fit, default=None)
            if cand is None:
                break
            used.add(cand["id"])
            xi.append((slot, cand))
        if len(xi) == 11:
            clubs[club["id"]] = dict(name=club["name"], league=club["leagueId"], xi=xi,
                                     xi_overall=statistics.mean(p["overall"] for _, p in xi))
    return clubs


def player_score(slot, p, sector):
    t, ph, m = p["attributes"]["technical"], p["attributes"]["physical"], p["attributes"]["mental"]
    ov = p["overall"]
    s = {
        "attack": ov * .45 + t["finishing"] * .25 + ph["pace"] * .15 + m["positioning"] * .15,
        "creation": ov * .35 + m["vision"] * .30 + t["passing"] * .20 + t["technique"] * .15,
        "midfield": ov * .40 + t["passing"] * .25 + m["decisionMaking"] * .20 + m["workRate"] * .15,
        "defence": ov * .40 + t["tackling"] * .30 + m["positioning"] * .15 + ph["strength"] * .15,
        "transition": ov * .35 + ph["pace"] * .30 + t["dribbling"] * .20 + t["passing"] * .15,
    }[sector]
    if slot == p["primaryPosition"]:
        pen = 0
    elif slot in (p["secondaryPositions"] or []):
        pen = -2
    elif LINE[slot] == LINE[p["primaryPosition"]]:
        pen = -5
    elif "GK" in (slot, p["primaryPosition"]):
        pen = -24
    else:
        pen = -9
    return s + pen


def sector(xi, weights, name, fatigue):
    num = den = 0.0
    for (slot, p), load in zip(xi, fatigue):
        w = weights[LINE[slot]]
        if w <= 0:
            continue
        num += w * (player_score(slot, p, name) - load * 0.045)
        den += w
    return num / den if den else 35.0


def strengths(xi, fatigue):
    attack = sector(xi, {"ATT": 1, "MID": .45, "DEF": .12, "GK": 0}, "attack", fatigue)
    creation = sector(xi, {"MID": 1, "ATT": .65, "DEF": .35, "GK": .05}, "creation", fatigue)
    transition = sector(xi, {"ATT": 1, "MID": .70, "DEF": .25, "GK": .05}, "transition", fatigue)
    defence = sector(xi, {"DEF": 1, "MID": .45, "ATT": .10, "GK": 0}, "defence", fatigue)
    gk_slot, gk = xi[0]
    g = gk["attributes"].get("goalkeeper")
    if g:
        goalkeeping = gk["overall"] * .40 + statistics.mean(
            [g["reflexes"], g["handling"], g["aerialReach"], g["oneOnOne"], g["distribution"]]) * .60
    else:
        goalkeeping = gk["overall"] * .55
    goalkeeping -= fatigue[0] * 0.030
    return dict(attack_index=attack * .55 + creation * .30 + transition * .15,
                defence_index=defence * .62 + goalkeeping * .38,
                goalkeeping=goalkeeping)


def fatigue_loads(xi, preset, minute):
    p = PRESETS[preset]
    intensity = 0.72 + p["pressing"] / 100 * .34 + p["counter"] / 100 * .22 + p["tempo"] / 100 * .20
    pos = {"GK": .30, "DEF": .85, "MID": 1.10, "ATT": 1.00}
    return [min(100.0, minute * intensity * pos[LINE[slot]] *
                (1.25 - pl["attributes"]["physical"]["stamina"] / 200.0)) for slot, pl in xi]


def preset_log(p, o):
    # Coeficientes do ENGINE_VERSION 4 (recalibrados por esta réplica;
    # a versão anterior dominava com pressão alta e anulava bloco baixo).
    lm = (p["tempo"] - 50) * .0016 + (o["tempo"] - 50) * .0016
    lm += (p["risk"] - 50) * .0022 + (o["risk"] - 50) * .0022
    lm += (p["pressing"] - 50) * .0016 + (p["counter"] - 50) * .0009
    lm -= (o["pressing"] - 50) * .0012 + (o["counter"] - 50) * .0006
    lm += max(0, o["line"] - 50) * .0035 - max(0, 50 - o["line"]) * .0032
    lm += max(0, o["line"] - 50) * max(0, p["direct"] - 50) * .00013
    lm -= max(0, 50 - p["line"]) * .0007
    lm += (p["width"] - o["width"]) * .0011
    lm += (p["direct"] - 50) * .0011 + (o["direct"] - 50) * .0008
    return lm


def mean_quality(preset):
    p = PRESETS[preset]
    return min(.145, max(.085, .108 + (p["direct"] - 50) * .00022 +
                         (p["risk"] - 50) * .00016 - (p["pressing"] - 50) * .00010))


def finishing_multiplier(xi):
    num = den = 0.0
    lw = {"ATT": 10.0, "MID": 4.2, "DEF": 1.1, "GK": .02}
    for slot, p in xi:
        fin = p["attributes"]["technical"]["finishing"]
        w = lw[LINE[slot]] * (0.55 + fin / 110.0)
        num += w * (0.80 + fin / 375.0)
        den += w
    return num / den


# E[prob. de gol por chance] com tetos, por integração Monte Carlo fixa.
_rolls = rng.random(400_000)
_raw = np.where(_rolls < .58, rng.uniform(.08, .68, 400_000),
                np.where(_rolls < .90, rng.uniform(.68, 1.85, 400_000),
                         rng.uniform(1.85, 4.60, 400_000))) / 0.949


def goal_prob_per_chance(preset, conv):
    xg = np.minimum(.92, mean_quality(preset) * _raw)
    return float(np.minimum(.94, xg * conv).mean()), float(xg.mean())


def minute_rates(home, away, hp, ap):
    """xG esperado por minuto (sem abertura/placar) e conversão, 0..89."""
    rates = []
    for minute in range(90):
        fh = fatigue_loads(home["xi"], hp, minute)
        fa = fatigue_loads(away["xi"], ap, minute)
        sh, sa = strengths(home["xi"], fh), strengths(away["xi"], fa)
        lh = (1.48 * math.exp((sh["attack_index"] - sa["defence_index"]) * .055 +
                              preset_log(PRESETS[hp], PRESETS[ap]) -
                              statistics.mean(fh) * .0016))
        la = (1.17 * math.exp((sa["attack_index"] - sh["defence_index"]) * .055 +
                              preset_log(PRESETS[ap], PRESETS[hp]) -
                              statistics.mean(fa) * .0016))
        rates.append((min(4.60, max(.12, lh)) / 90.0, min(4.60, max(.12, la)) / 90.0,
                      sh, sa))
    return rates


def simulate(home, away, hp, ap, n=20000):
    rates = minute_rates(home, away, hp, ap)
    conv_h = finishing_multiplier(home["xi"]) * (1.16 - rates[0][3]["goalkeeping"] / 468.75)
    conv_a = finishing_multiplier(away["xi"]) * (1.16 - rates[0][2]["goalkeeping"] / 468.75)
    # conversão por xG: gol esperado = xG * conv ajustado pelos tetos
    ph, xgh = goal_prob_per_chance(hp, conv_h)
    pa, xga = goal_prob_per_chance(ap, conv_a)
    eff_h = ph / mean_quality(hp)   # gols por unidade de xG esperado
    eff_a = pa / mean_quality(ap)
    openness = np.clip(np.exp(rng.normal(0, .16, n) - .0128), .62, 1.58)
    gh = np.zeros(n, dtype=int)
    ga = np.zeros(n, dtype=int)
    for minute, (rh, ra, _, _) in enumerate(rates):
        mh = np.ones(n)
        ma = np.ones(n)
        if minute >= 60:
            mh = np.where(gh < ga, math.exp(.09), np.where(gh > ga, math.exp(-.05), 1.0))
            ma = np.where(ga < gh, math.exp(.09), np.where(ga > gh, math.exp(-.05), 1.0))
        gh += rng.poisson(rh * eff_h * openness * mh)
        ga += rng.poisson(ra * eff_a * openness * ma)
    xg_h = sum(r[0] for r in rates) * (xgh / mean_quality(hp))
    xg_a = sum(r[1] for r in rates) * (xga / mean_quality(ap))
    return dict(home_goals=float(gh.mean()), away_goals=float(ga.mean()),
                home_xg=xg_h, away_xg=xg_a,
                home_win=float((gh > ga).mean()), draw=float((gh == ga).mean()),
                away_win=float((gh < ga).mean()),
                points_home=float((3 * (gh > ga) + (gh == ga)).mean()))


def costs(preset, xi):
    p = PRESETS[preset]
    yellow = min(3.4, max(.5, 1.55 + (p["pressing"] - 50) * .012 +
                          (p["counter"] - 50) * .006 + (p["risk"] - 50) * .004))
    red = min(.09, max(.005, .030 + (p["pressing"] - 50) * .0006))
    loads = fatigue_loads(xi, preset, 90)
    load_factor = 1 + (p["pressing"] - 50) * .004 + (p["tempo"] - 50) * .003
    injuries = 0.0
    for (slot, pl), load in zip(xi, loads):
        avg_load = load / 2  # carga média ao longo do jogo
        injuries += 0.020 * (1 + max(0, pl["age"] - 30) * .05) * \
            (1 + avg_load / 90.0) * load_factor
    return dict(yellow=yellow, red=red, fatigue_final=statistics.mean(loads),
                injuries_expected=injuries)


def main():
    clubs = load_clubs()
    ordered = sorted(clubs.values(), key=lambda c: c["xi_overall"])
    median = ordered[len(ordered) // 2]
    p90 = ordered[int(len(ordered) * .90)]
    p10 = ordered[int(len(ordered) * .10)]
    print(f"clubes com XI: {len(clubs)} | mediana {median['name']} XI {median['xi_overall']:.1f} | "
          f"p90 {p90['name']} {p90['xi_overall']:.1f} | p10 {p10['name']} {p10['xi_overall']:.1f}")
    names = list(PRESETS)
    matrix, points = {}, {}
    for hp in names:
        for ap in names:
            r = simulate(median, median, hp, ap)
            matrix[f"{hp} x {ap}"] = r
            points.setdefault(hp, []).append(r["points_home"])
            # visitante: pontos do preset ap no mesmo confronto
            points.setdefault(ap, []).append(3 * r["away_win"] + r["draw"])
    print("\nMatriz times iguais (mandante x visitante): gols H-A, V/E/D do mandante")
    print("mandante\\visitante " + " | ".join(f"{n:>22}" for n in names))
    for hp in names:
        row = []
        for ap in names:
            r = matrix[f"{hp} x {ap}"]
            row.append(f"{r['home_goals']:.2f}-{r['away_goals']:.2f} "
                       f"{r['home_win']*100:.0f}/{r['draw']*100:.0f}/{r['away_win']*100:.0f}")
        print(f"{hp:>18} " + " | ".join(f"{c:>22}" for c in row))
    print("\nPontos/jogo médio do preset (casa+fora contra todos, times iguais):")
    avg_points = {k: statistics.mean(v) for k, v in points.items()}
    for k, v in sorted(avg_points.items(), key=lambda kv: -kv[1]):
        c = costs(k, median["xi"])
        print(f"  {k:>15}: {v:.3f} pts | amarelos {c['yellow']:.2f} vermelho {c['red']:.3f} "
              f"fadiga final {c['fatigue_final']:.0f} lesões esp. {c['injuries_expected']:.3f}/jogo")
    base = simulate(median, median, "equilibrado", "equilibrado")
    print(f"\nEquilibrado x equilibrado: {base['home_goals']:.2f}-{base['away_goals']:.2f} "
          f"gols {base['home_goals']+base['away_goals']:.2f} xG {base['home_xg']+base['away_xg']:.2f} "
          f"V/E/D {base['home_win']*100:.1f}/{base['draw']*100:.1f}/{base['away_win']*100:.1f}")
    print("\nFavorito (p90) x azarão (p10), mandante favorito / mandante azarão:")
    fav = {}
    for hp in names:
        for ap in names:
            r1 = simulate(p90, p10, hp, ap, n=12000)
            r2 = simulate(p10, p90, ap, hp, n=12000)
            fav[f"{hp} x {ap}"] = dict(fav_home=r1, dog_home=r2)
    for hp in names:
        cells = []
        for ap in names:
            r = fav[f"{hp} x {ap}"]["fav_home"]
            cells.append(f"{r['home_win']*100:.0f}%/{r['draw']*100:.0f}%")
        print(f"  fav {hp:>15} vence/empata vs: " + " | ".join(
            f"{ap} {c}" for ap, c in zip(names, cells)))
    dog_points = {k: [] for k in names}
    fav_points = {k: [] for k in names}
    for hp in names:
        for ap in names:
            r1 = fav[f"{hp} x {ap}"]["fav_home"]
            r2 = fav[f"{hp} x {ap}"]["dog_home"]
            fav_points[hp].append(r1["points_home"])
            fav_points[hp].append(3 * r2["away_win"] + r2["draw"])
            dog_points[ap].append(3 * r1["away_win"] + r1["draw"])
            dog_points[ap].append(r2["points_home"])
    print("Pontos/jogo como favorito (p90 vs p10): " +
          ", ".join(f"{k} {statistics.mean(v):.3f}" for k, v in
                    sorted(fav_points.items(), key=lambda kv: -statistics.mean(kv[1]))))
    print("Pontos/jogo como azarão (p10 vs p90): " +
          ", ".join(f"{k} {statistics.mean(v):.3f}" for k, v in
                    sorted(dog_points.items(), key=lambda kv: -statistics.mean(kv[1]))))
    out = dict(median_club=median["name"], median_xi=median["xi_overall"],
               p90_club=p90["name"], p90_xi=p90["xi_overall"],
               p10_club=p10["name"], p10_xi=p10["xi_overall"],
               matrix_equal=matrix, avg_points_equal=avg_points,
               costs={k: costs(k, median["xi"]) for k in names},
               fav_points={k: statistics.mean(v) for k, v in fav_points.items()},
               dog_points={k: statistics.mean(v) for k, v in dog_points.items()})
    path = os.path.join(os.path.dirname(__file__), "replica-presets-resultado.json")
    json.dump(out, open(path, "w"), indent=1, ensure_ascii=False)
    print(f"\nresultado salvo em {path}")


if __name__ == "__main__":
    main()
