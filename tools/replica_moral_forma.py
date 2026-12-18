#!/usr/bin/env python3
"""Réplica executada de moral, forma e vestiário sobre a base v1.

Replica as fórmulas de PeopleEngine (resultado, nota contra esperado,
minutos contra papel/promessa, salário contra a mediana, dívida de
promessa e atração para a linha de base), o drift semanal de treino
para 50 e a cobrança semanal da base para jovens reais ≤20.

Cenário declarado (não é o harness): 170 elencos reais, papel inicial
pela hierarquia de overall da criação de carreira, temporada
normalizada de 38 jogos, XI 1-4-3-3 por overall com ruído de seleção
(σ=2, forma/moral pesando 0,02 por ponto), 5 substituições, placar
Poisson pela diferença de força do XI, nota pelo modelo de eventos do
motor (gols/assistências/xG/defesas/cartões/gols sofridos/fadiga
aproximada por minutos). Treino em regime normal do auxiliar: só o
drift de moral para 50, sem fadiga extrema nem recuperação especial.
Sem lesões, mercado, promessas no cenário-base nem troca de papel.

Além da temporada, cenários determinísticos isolam titular, reserva,
rotação, jovem sem minutos, estrela mal paga, promessa quebrada/
cumprida e sequências de 10 vitórias/derrotas.

Variantes: "antes" é o desenho encontrado; "depois" aplica a
recalibração registrada no relatório. Saída em
tools/replica-moral-forma-resultado.json. Prova final é o harness
multi-ano no CI.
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
REPS = 30
MATCHES = 38

ROLE_EXPECTED = {
    "KEY_PLAYER": 82, "FIRST_TEAM": 68, "ROTATION": 42,
    "BACKUP": 18, "YOUTH": 12,
}
ROLE_ADJ = {
    "KEY_PLAYER": 3.0, "FIRST_TEAM": 2.0, "ROTATION": 0.0,
    "BACKUP": -2.0, "YOUTH": -1.0,
}
LINE = {}
for pos in ["GK"]:
    LINE[pos] = "GK"
for pos in ["LB", "CB", "RB", "LWB", "RWB"]:
    LINE[pos] = "DEF"
for pos in ["CDM", "CM", "CAM", "LM", "RM"]:
    LINE[pos] = "MID"
for pos in ["LW", "RW", "ST", "CF"]:
    LINE[pos] = "ATT"

VARIANTS = {
    "antes": {
        "minutes_coef": 0.07, "promise_coef": 0.04,
        "promise_bonus_coef": 0.02, "baseline_pull": 0.08,
        "academy_no_minutes_young": -1, "academy_no_minutes_old": -2,
        "fractional": False, "training_drift": 1.0,
        "form_line_adj": {"GK": -0.05, "DEF": 0.0, "MID": 0.05, "ATT": 0.05},
    },
    # Recalibração registrada: minutos/promessa são desvio recorrente
    # contra expectativa, não evento novo a cada jogo; coeficientes
    # menores e atração mais forte transformam o efeito em equilíbrio
    # legível em vez de saturação. Base sem minutos cobra 1/semana só
    # de quem já tem expectativa profissional relevante.
    "depois": {
        "minutes_coef": 0.035, "promise_coef": 0.025,
        "promise_bonus_coef": 0.0125, "baseline_pull": 0.10,
        "academy_no_minutes_young": 0, "academy_no_minutes_old": -1,
        "fractional": True, "training_drift": 0.0,
        "form_line_adj": {"GK": -0.22, "DEF": -0.23, "MID": 0.03, "ATT": 0.17},
        "role_expected": {"KEY_PLAYER": 78, "FIRST_TEAM": 56, "ROTATION": 24, "BACKUP": 8, "YOUTH": 4},
    },
}


def clamp(v, lo, hi):
    return max(lo, min(hi, v))


def kround(v):
    return math.floor(v + 0.5)


def quantile(vals, p):
    vals = sorted(vals)
    pos = p * (len(vals) - 1)
    lo = int(pos)
    hi = min(lo + 1, len(vals) - 1)
    return vals[lo] + (vals[hi] - vals[lo]) * (pos - lo)


def summary(vals):
    return {
        "n": len(vals),
        "media": round(statistics.fmean(vals), 2),
        "p10": round(quantile(vals, 0.10), 2),
        "p50": round(quantile(vals, 0.50), 2),
        "p90": round(quantile(vals, 0.90), 2),
        "pct_ate_10": round(100 * sum(v <= 10 for v in vals) / len(vals), 2),
        "pct_ate_30": round(100 * sum(v <= 30 for v in vals) / len(vals), 2),
        "pct_70_mais": round(100 * sum(v >= 70 for v in vals) / len(vals), 2),
        "pct_90_mais": round(100 * sum(v >= 90 for v in vals) / len(vals), 2),
    }


def wage_adjustment(wage, median):
    if not wage or not median:
        return 0.0
    return clamp(math.log(max(0.05, wage / median)) * 6.0, -8.0, 6.0)


def morale_after(p, minutes, rating_delta, result_component, participated,
                 cfg, debt=None):
    debt = p["debt"] if debt is None else debt
    result = result_component * (1.0 if participated else 0.5)
    rating = clamp(rating_delta * 3.0, -6.0, 6.0) if rating_delta is not None else 0.0
    expected = p["promised"] if p["promised"] is not None else cfg.get("role_expected", ROLE_EXPECTED)[p["role"]]
    minutes_c = clamp((minutes - expected) * cfg["minutes_coef"], -6.0, 6.0)
    if p["promised"] is None:
        promise_c = 0.0
    elif minutes < p["promised"]:
        promise_c = -min(4.0, (p["promised"] - minutes) * cfg["promise_coef"])
    else:
        promise_c = min(2.0, (minutes - p["promised"]) * cfg["promise_bonus_coef"])
    baseline = (50.0 + wage_adjustment(p["wage"], p["median_wage"])
                + ROLE_ADJ[p["role"]] - min(10.0, debt / 45.0))
    pull = (baseline - p["morale"]) * cfg["baseline_pull"]
    delta = clamp(result + rating + minutes_c + promise_c + pull, -12.0, 12.0)
    if cfg.get("fractional"):
        return clamp(p["morale"] + delta, 0, 100)
    return clamp(p["morale"] + kround(delta), 0, 100)


def form_after(form, minutes, rating_delta):
    if rating_delta is None:
        return form
    target = clamp(50.0 + rating_delta * 25.0, 0.0, 100.0)
    weight = 0.35 * min(1.0, minutes / 90.0)
    return clamp(form + kround((target - form) * weight), 0, 100)


def expected_rating(p, own_strength, opp_strength, cfg):
    adj = cfg["form_line_adj"][p["line"]]
    gap = opp_strength - own_strength
    return clamp(6.05 + (p["overall"] - 72) * 0.028 + adj - gap * 0.018,
                 5.0, 7.6)


def initial_role(rank, age):
    if rank <= 3:
        return "KEY_PLAYER"
    if rank <= 14:
        return "FIRST_TEAM"
    if rank <= 20:
        return "ROTATION"
    return "YOUTH" if age <= 18 else "BACKUP"


def build_squads():
    by_club = collections.defaultdict(list)
    for p in PKG["players"]:
        if p["clubId"]:
            by_club[p["clubId"]].append(p)
    clubs = {c["id"]: c for c in PKG["clubs"]}
    squads = {}
    for club_id, players in by_club.items():
        ranked = sorted(players, key=lambda p: (-p["overall"], p["id"]))
        median_wage = statistics.median(p["weeklyWageEur"] for p in players)
        squad = []
        for i, p in enumerate(ranked):
            squad.append({
                "id": p["id"], "club": club_id,
                "league": clubs[club_id]["leagueId"],
                "age": p["age"], "overall": p["overall"],
                "potential": p["potential"], "wage": p["weeklyWageEur"],
                "median_wage": median_wage,
                "line": LINE.get(p["primaryPosition"], "MID"),
                "role": initial_role(i + 1, p["age"]), "rank": i + 1,
                "promised": None, "debt": 0, "morale": 50, "form": 50,
                "expectation": clamp(35 + (p["potential"] - 65), 20, 85),
                "minutes_total": 0,
            })
        squads[club_id] = squad
    return squads


def poisson(rng, lam):
    limit = math.exp(-lam)
    k, prob = 0, 1.0
    while True:
        prob *= rng.random()
        if prob <= limit:
            return k
        k += 1


def pick_xi(squad, rng):
    quotas = {"GK": 1, "DEF": 4, "MID": 3, "ATT": 3}
    scored = []
    for p in squad:
        score = (p["overall"] + rng.gauss(0, 2.0)
                 + (p["morale"] - 50) * 0.02 + (p["form"] - 50) * 0.02)
        scored.append((score, p))
    xi, used = [], set()
    for line, quota in quotas.items():
        cands = sorted((s for s in scored if s[1]["line"] == line),
                       key=lambda s: -s[0])
        for _, p in cands[:quota]:
            xi.append(p)
            used.add(p["id"])
    if len(xi) < 11:  # elenco sem linha completa: completa por score
        for _, p in sorted(scored, key=lambda s: -s[0]):
            if p["id"] not in used:
                xi.append(p)
                used.add(p["id"])
            if len(xi) == 11:
                break
    bench = [p for _, p in sorted(scored, key=lambda s: -s[0])
             if p["id"] not in used]
    return xi, bench


def simulate_season(squad_template, league_strengths, rng, cfg):
    squad = [dict(p) for p in squad_template]
    for match in range(MATCHES):
        xi, bench = pick_xi(squad, rng)
        own = statistics.fmean(p["overall"] for p in xi)
        opp = rng.choice(league_strengths)
        home = match % 2 == 0
        lam_for = clamp(1.35 * math.exp((own - opp) * 0.045)
                        * (1.12 if home else 0.90), 0.25, 3.6)
        lam_against = clamp(1.35 * math.exp((opp - own) * 0.045)
                            * (0.90 if home else 1.12), 0.25, 3.6)
        goals_for = poisson(rng, lam_for)
        goals_against = poisson(rng, lam_against)
        margin = goals_for - goals_against
        result_c = (4.0 if margin > 0 else -4.0 if margin < 0 else
                    1.0 if opp - own >= 5 else -1.0 if own - opp >= 5 else 0.0)
        if abs(margin) >= 3:
            result_c += 1.0 if margin > 0 else -1.0

        minutes = {p["id"]: 90 for p in xi}
        outfield_xi = [p for p in xi if p["line"] != "GK"]
        outfield_bench = [p for p in bench if p["line"] != "GK"][:9]
        subs = []
        if outfield_bench:
            weights = [math.exp((p["overall"] - 70) / 4.0)
                       for p in outfield_bench]
            pool = list(zip(weights, outfield_bench))
            for _ in range(min(5, len(pool))):
                total = sum(w for w, _ in pool)
                draw = rng.random() * total
                acc = 0.0
                for i, (w, p) in enumerate(pool):
                    acc += w
                    if draw <= acc:
                        subs.append(p)
                        pool.pop(i)
                        break
        replaced = rng.sample(outfield_xi, min(len(subs), len(outfield_xi)))
        for sub, starter in zip(subs, replaced):
            entry = rng.randint(55, 85)
            minutes[starter["id"]] = entry
            minutes[sub["id"]] = 90 - entry
        participants = xi + subs

        # Eventos para a nota, alocados entre participantes.
        goals = collections.Counter()
        assists = collections.Counter()
        goal_weight = {"GK": 0.01, "DEF": 0.35, "MID": 1.0, "ATT": 2.6}
        for _ in range(goals_for):
            weights = [goal_weight[p["line"]]
                       * math.exp((p["overall"] - 75) / 6.0)
                       * minutes[p["id"]] / 90.0 for p in participants]
            scorer = rng.choices(participants, weights=weights)[0]
            goals[scorer["id"]] += 1
            if rng.random() < 0.75:
                others = [p for p in participants if p["id"] != scorer["id"]]
                aw = [{"GK": 0.05, "DEF": 0.5, "MID": 1.4, "ATT": 1.1}[p["line"]]
                      * minutes[p["id"]] / 90.0 for p in others]
                assists[rng.choices(others, weights=aw)[0]["id"]] += 1

        participant_ids = {p["id"] for p in participants}
        for p in squad:
            played = minutes.get(p["id"], 0)
            p["minutes_total"] += played
            rating_delta = None
            if p["id"] in participant_ids and played >= 15:
                rating = 6.15
                rating += goals[p["id"]] * 0.85 + assists[p["id"]] * 0.55
                xg = goals[p["id"]] * 0.55 + rng.expovariate(1 / 0.18) \
                    * {"GK": 0.0, "DEF": 0.35, "MID": 0.8, "ATT": 1.5}[p["line"]] \
                    * played / 90.0
                rating += min(0.45, xg * 0.35)
                if p["line"] == "GK":
                    saves = poisson(rng, 1.2 + goals_against * 1.1)
                    rating += min(0.60, saves * 0.11)
                if rng.random() < 0.16 * played / 90.0:
                    rating -= 0.28
                if p["line"] == "GK":
                    rating += -goals_against * 0.32 + (0.45 if goals_against == 0 else 0)
                elif p["line"] == "DEF":
                    rating += -goals_against * 0.14 + (0.22 if goals_against == 0 else 0)
                rating -= played * 0.75 / 420.0
                rating = clamp(rating, 4.0, 10.0)
                rating_delta = rating - expected_rating(p, own, opp, cfg)
            p["morale"] = morale_after(
                p, played, rating_delta, result_c,
                p["id"] in participant_ids, cfg)
            p["form"] = form_after(p["form"], played, rating_delta)
            # Treino semanal em regime normal: drift de 1 para 50.
            drift = cfg["training_drift"]
            if p["morale"] > 50:
                p["morale"] = max(50, p["morale"] - drift)
            elif p["morale"] < 50:
                p["morale"] = min(50, p["morale"] + drift)
            # Base: jovem real ≤20 sem minutos profissionais na semana.
            if p["age"] <= 20:
                expected = max(1, int((10 + p["expectation"] / 3)
                                      * (0.25 if p["age"] <= 15 else
                                         0.5 if p["age"] == 16 else
                                         0.75 if p["age"] == 17 else 1.0)))
                if played >= 60:
                    delta, exp_delta = 2, 1
                elif played >= expected:
                    delta, exp_delta = 1, 0
                elif played > 0:
                    delta = -1 if played * 2 < expected else 0
                    exp_delta = 0
                else:
                    if cfg is VARIANTS["depois"]:
                        delta = (cfg["academy_no_minutes_old"]
                                 if p["age"] >= 18 and expected >= 20 else 0)
                    else:
                        delta = (cfg["academy_no_minutes_young"]
                                 if p["age"] <= 16
                                 else cfg["academy_no_minutes_old"])
                    exp_delta = -1
                p["morale"] = clamp(p["morale"] + delta, 0, 100)
                p["expectation"] = clamp(p["expectation"] + exp_delta, 5, 95)
    return squad


def season_metrics(cfg):
    squads = build_squads()
    strengths = {}
    for club_id, squad in squads.items():
        xi = sorted(squad, key=lambda p: -p["overall"])[:11]
        strengths[club_id] = statistics.fmean(p["overall"] for p in xi)
    by_league = collections.defaultdict(list)
    for club_id, squad in squads.items():
        by_league[squad[0]["league"]].append(strengths[club_id])

    rng = random.Random(SEED)
    morale_by_role = collections.defaultdict(list)
    form_by_role = collections.defaultdict(list)
    morale_youth = []
    morale_underpaid_star = []
    form_by_line = collections.defaultdict(list)
    club_morale = []
    club_dispersion = []
    minutes_by_role = collections.defaultdict(list)
    all_morale, all_form = [], []
    for club_id in sorted(squads):
        league = squads[club_id][0]["league"]
        for _ in range(REPS):
            squad = simulate_season(squads[club_id], by_league[league],
                                    rng, cfg)
            morales = [p["morale"] for p in squad]
            club_morale.append(statistics.fmean(morales))
            club_dispersion.append(statistics.pstdev(morales))
            for p in squad:
                morale_by_role[p["role"]].append(p["morale"])
                form_by_role[p["role"]].append(p["form"])
                minutes_by_role[p["role"]].append(p["minutes_total"] / MATCHES)
                form_by_line[p["line"]].append(p["form"])
                all_morale.append(p["morale"])
                all_form.append(p["form"])
                if p["age"] <= 20:
                    morale_youth.append(p["morale"])
                if p["rank"] <= 3 and p["wage"] < 1.5 * p["median_wage"]:
                    morale_underpaid_star.append(p["morale"])
    return {
        "moral_geral": summary(all_morale),
        "forma_geral": summary(all_form),
        "moral_por_papel": {r: summary(v) for r, v in sorted(morale_by_role.items())},
        "forma_por_papel": {r: summary(v) for r, v in sorted(form_by_role.items())},
        "minutos_por_jogo_por_papel": {
            r: round(statistics.fmean(v), 1)
            for r, v in sorted(minutes_by_role.items())},
        "moral_jovens_ate_20": summary(morale_youth),
        "moral_estrela_salario_relativo_baixo": summary(morale_underpaid_star),
        "forma_por_linha": {r: summary(v) for r, v in sorted(form_by_line.items())},
        "moral_media_clube": summary(club_morale),
        "dispersao_moral_clube_media": round(statistics.fmean(club_dispersion), 2),
    }


def archetype(role="FIRST_TEAM", wage_ratio=1.0, promised=None, age=27,
              expectation=50):
    return {"role": role, "wage": wage_ratio * 10000, "median_wage": 10000,
            "promised": promised, "debt": 0, "morale": 50, "form": 50,
            "age": age, "expectation": expectation}


def run_archetype(p, minutes_seq, result_seq, cfg, academy=False):
    p = dict(p)
    for minutes, result in zip(minutes_seq, result_seq):
        if p["promised"] is not None:
            p["debt"] = max(0, p["debt"] + p["promised"] - minutes)
        p["morale"] = morale_after(p, minutes, 0.0 if minutes >= 15 else None,
                                   result, minutes > 0, cfg)
        drift = cfg["training_drift"]
        if p["morale"] > 50:
            p["morale"] = max(50, p["morale"] - drift)
        elif p["morale"] < 50:
            p["morale"] = min(50, p["morale"] + drift)
        if academy:
            expected = max(1, int((10 + p["expectation"] / 3)
                                  * (0.5 if p["age"] == 16 else
                                     0.75 if p["age"] == 17 else 1.0)))
            if minutes >= 60:
                delta, exp_delta = 2, 1
            elif minutes >= expected:
                delta, exp_delta = 1, 0
            elif minutes > 0:
                delta = -1 if minutes * 2 < expected else 0
                exp_delta = 0
            else:
                if cfg is VARIANTS["depois"]:
                    delta = (cfg["academy_no_minutes_old"]
                             if p["age"] >= 18 and expected >= 20 else 0)
                else:
                    delta = (cfg["academy_no_minutes_young"] if p["age"] <= 16
                             else cfg["academy_no_minutes_old"])
                exp_delta = -1
            p["morale"] = clamp(p["morale"] + delta, 0, 100)
            p["expectation"] = clamp(p["expectation"] + exp_delta, 5, 95)
    return p


def scenarios(cfg):
    draw = [0.0] * MATCHES
    out = {}
    for role, minutes in [("KEY_PLAYER", 90), ("FIRST_TEAM", 90),
                          ("FIRST_TEAM", 0), ("ROTATION", 25),
                          ("ROTATION", 0), ("BACKUP", 0), ("YOUTH", 0)]:
        key = f"{role.lower()}_{minutes}min_empates"
        out[key] = round(run_archetype(archetype(role), [minutes] * MATCHES,
                                 draw, cfg)["morale"], 1)
    for age, exp in [(16, 35), (18, 50), (20, 70)]:
        p = run_archetype(archetype("ROTATION", age=age, expectation=exp),
                          [0] * MATCHES, draw, cfg, academy=True)
        out[f"jovem_{age}_sem_minutos"] = round(p["morale"], 1)
    for ratio in [0.25, 0.5, 1.0, 2.0, 4.0]:
        out[f"estrela_salario_{ratio}x_titular"] = round(run_archetype(
            archetype("KEY_PLAYER", wage_ratio=ratio), [90] * MATCHES,
            draw, cfg)["morale"], 1)
    for minutes in [0, 20, 42, 68, 90]:
        p = run_archetype(archetype("FIRST_TEAM", promised=68),
                          [minutes] * MATCHES, draw, cfg)
        out[f"promessa68_joga{minutes}"] = {
            "moral": round(p["morale"], 1), "divida_min": p["debt"]}
    for label, result in [("10_vitorias", 4.0), ("10_derrotas", -4.0)]:
        out[f"titular_{label}"] = round(run_archetype(
            archetype("FIRST_TEAM"), [90] * 10, [result] * 10, cfg)["morale"], 1)
        out[f"reserva_{label}"] = round(run_archetype(
            archetype("BACKUP"), [0] * 10, [result] * 10, cfg)["morale"], 1)
    # Forma: nota sistematicamente acima/abaixo do esperado.
    for delta in [-1.0, -0.5, 0.0, 0.5, 1.0]:
        form = 50
        for _ in range(10):
            form = form_after(form, 90, delta)
        out[f"forma_10_jogos_delta_{delta}"] = form
    return out


def main():
    result = {
        "premissa": {
            "clubes": 170, "jogadores_com_clube": sum(
                1 for p in PKG["players"] if p["clubId"]),
            "temporadas_por_clube": REPS, "jogos_por_temporada": MATCHES,
            "seed": SEED,
        }
    }
    for name, cfg in VARIANTS.items():
        result[name] = {
            "temporada": season_metrics(cfg),
            "cenarios": scenarios(cfg),
        }
        print(name, json.dumps(result[name]["cenarios"], ensure_ascii=False))
        print(name, "moral por papel",
              {r: (v["media"], v["p10"], v["pct_ate_30"])
               for r, v in result[name]["temporada"]["moral_por_papel"].items()})
        print(name, "jovens", result[name]["temporada"]["moral_jovens_ate_20"])
        print(name, "forma", result[name]["temporada"]["forma_geral"],
              {r: v["media"] for r, v in
               result[name]["temporada"]["forma_por_linha"].items()})
    out = ROOT / "tools/replica-moral-forma-resultado.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=2))
    print("escrito", out)


if __name__ == "__main__":
    main()
