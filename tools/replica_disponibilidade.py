#!/usr/bin/env python3
"""Réplica Monte Carlo de lesões, suspensões e disponibilidade de elenco.

Replica, a partir do código Kotlin:
- MatchEngine.resolveInjuries: p=0,020 x idade(>30: +5%/ano) x
  (1+fadigaDeJogo/90) x carga do preset (pressão/ritmo), semanas
  55% 1-2 / 30% 3-5 / 15% 6-12;
- MatchEngine.resolveCards: lambda de amarelo por preset, pesos por
  linha/workRate/fadiga, 2º amarelo expulsa (1 jogo), vermelho direto
  Bernoulli lambda~0,030 (2 jogos);
- PeopleEngine: 5 amarelos acumulados = 1 jogo e zera; expulsão soma e
  zera acúmulo; suspensão cumpre fora na competição; lesão de partida
  dias=semanasx7 ajustados pelo médico (factorMilli -4/ponto, neutro 60)
  e recuperação diária com velocidade do médico (+6/ponto);
- TrainingEngine: risco semanal de lesão de treino (base 4‰, razão
  aguda/crônica, intensidade do auxiliar, fadiga, fitness, idade,
  preparador/instalações), duração (5+U0..38) x severidade(risco) 4..49d;
  carga aguda/crônica e fadiga crônica (treino+partida-recuperação diária
  de pessoas e treino).

Cenário: elencos reais da base v1 (170 clubes), 38 rodadas, 1 jogo/semana
(congestionado: 2 jogos/semana nas rodadas 15-24), auxiliar dosando
intensidade como no núcleo, XI provável por overall entre disponíveis
(1 goleiro + 10 de linha), banco 9. Simplificações declaradas: lesão/cartão
só no XI (banco sem evento), sem substituição forçada mudando minutos,
fitness simplificado, uma competição só (suspensão sempre cumpre na
rodada seguinte), sem mercado/base repondo elenco. Ordem de grandeza para
detectar distorção; prova final é o harness no CI.
"""
import json
import math
import os
import random
import statistics

BASE = os.path.join(os.path.dirname(__file__), "..", "dados", "pacote-v1.json")
OUT = os.path.join(os.path.dirname(__file__), "replica-disponibilidade-resultado.json")

PRESETS = {
    "equilibrado": dict(tempo=50, pressing=50, risk=50, counter=50),
    "pressao_alta": dict(tempo=75, pressing=90, risk=65, counter=90),
    "posse_de_bola": dict(tempo=45, pressing=60, risk=40, counter=65),
    "contra_ataque": dict(tempo=70, pressing=35, risk=55, counter=25),
    "bloco_baixo": dict(tempo=35, pressing=20, risk=30, counter=15),
}
LINE = {"GK": "GK", "RB": "DEF", "CB": "DEF", "LB": "DEF", "RWB": "DEF", "LWB": "DEF",
        "DM": "MID", "CM": "MID", "AM": "MID", "RM": "MID", "LM": "MID",
        "RW": "ATT", "LW": "ATT", "CF": "ATT", "ST": "ATT"}
POS_LOAD = {"GK": 0.30, "DEF": 0.85, "MID": 1.10, "ATT": 1.00}
CARD_W = {"DEF": 6.0, "MID": 5.0, "ATT": 2.4, "GK": 0.5}
ROUNDS = 38


def factor_milli(quality, per_point):
    return max(700, min(1350, 1000 + (max(1, min(100, quality)) - 60) * per_point))


def load_squads():
    data = json.load(open(BASE))
    by_club = {}
    for p in data["players"]:
        if p["clubId"]:
            by_club.setdefault(p["clubId"], []).append(p)
    squads = []
    for club in data["clubs"]:
        squad = by_club.get(club["id"], [])
        if len(squad) >= 18:
            squads.append(squad)
    return squads


def poisson(rng, lam):
    # Knuth; lambda pequeno (<4)
    limit = math.exp(-lam)
    k, p = 0, 1.0
    while True:
        p *= rng.random()
        if p <= limit:
            return k
        k += 1


def run(squads, preset_name, quality, congested, seed, assistant_quality=None):
    if assistant_quality is None:
        assistant_quality = quality
    rng = random.Random(seed)
    pr = PRESETS[preset_name]
    med_days = factor_milli(quality, -4) / 1000.0
    med_speed = factor_milli(quality, 6) / 1000.0
    load_factor = 1.0 + (pr["pressing"] - 50) * 0.004 + (pr["tempo"] - 50) * 0.003
    yellow_lam = max(0.5, min(3.4, 1.55 + (pr["pressing"] - 50) * 0.012
                              + (pr["counter"] - 50) * 0.006 + (pr["risk"] - 50) * 0.004))
    red_lam = max(0.005, min(0.09, 0.030 + (pr["pressing"] - 50) * 0.0006))
    match_intensity = 0.72 + pr["pressing"] / 100 * 0.34 + pr["counter"] / 100 * 0.22 \
        + pr["tempo"] / 100 * 0.20
    people_intensity = 0.85 + ((pr["pressing"] + pr["counter"] + pr["tempo"]) / 3) / 100 * 0.3
    fitness_factor = factor_milli(quality, -4) / 1000.0

    agg = dict(match_inj=0, train_inj=0, inj_days=0.0, yellows=0, reds=0,
               susp_matches=0, unavail_per_round=[], incomplete=0, no_gk=0,
               club_rounds=0, xi_overall_loss=[], fatigue_xi=[],
               inj_days_list=[], train_days_list=[])
    for squad in squads:
        players = [dict(age=p["age"], ov=p["overall"], line=LINE[p["primaryPosition"]],
                        stamina=p["attributes"]["physical"]["stamina"],
                        work=p["attributes"]["mental"]["workRate"],
                        fatigue=0.0, fitness=100.0, acute=0.0, chronic=0.0,
                        inj=0.0, susp=0, yellows=0) for p in squad]
        best_xi_ov = None
        for rnd in range(ROUNDS):
            matches = 2 if (congested and 15 <= rnd < 25) else 1
            # --- semana de treino (auxiliar dosa intensidade) ---
            avg_fat = statistics.mean(p["fatigue"] for p in players)
            inj_share = sum(1 for p in players if p["inj"] > 0) / len(players)
            if matches >= 2 or avg_fat >= 65 or inj_share >= 0.35:
                intensity, load_pts = "LOW", 35
            elif avg_fat <= 35 and inj_share < 0.15 and assistant_quality >= 75:
                intensity, load_pts = "HIGH", 85
            else:
                intensity, load_pts = "MODERATE", 60
            if avg_fat >= 78 or inj_share >= 0.4:
                intensity, load_pts = "LOW", 35
            for p in players:
                injured = p["inj"] > 0
                pts = 15 if injured else load_pts
                p["acute"] += pts * 1000
                p["chronic"] += pts * 310
                ratio = p["acute"] / max(p["chronic"], 260_000)
                if injured:
                    p["fatigue"] = max(0.0, p["fatigue"] - 8)
                else:
                    mitigation = 1.0 - (quality - 60) * 0.002
                    p["fatigue"] = min(100.0, p["fatigue"]
                                       + round(pts * 0.220 * mitigation))
                    if p["fatigue"] >= 80:
                        p["fitness"] = max(20.0, p["fitness"] - 5)
                    elif p["fatigue"] >= 65:
                        p["fitness"] = max(20.0, p["fitness"] - 2)
                    elif 30 <= pts <= 90:
                        p["fitness"] = min(100.0, p["fitness"] + 3)
                    risk = 4.0
                    if ratio > 1.15:
                        risk += (ratio - 1.15) * 45.0
                    risk += {"LOW": -2.0, "MODERATE": 0.0, "HIGH": 2.0}[intensity]
                    if p["fatigue"] > 60:
                        risk += (p["fatigue"] - 60) * 0.9
                    if p["fitness"] < 70:
                        risk += (70 - p["fitness"]) * 0.6
                    if p["age"] > 30:
                        risk += (p["age"] - 30) * 1.2
                    if p["age"] < 18:
                        risk += 2.0
                    risk -= (quality - 60) * 0.08
                    risk = max(1, min(180, round(risk)))
                    if rng.random() * 1000 < risk:
                        severity = max(0.7, min(1.6, risk / 50.0))
                        days = max(4, min(49, round((5 + rng.randint(0, 38)) * severity)))
                        p["inj"] = float(days)
                        p["fitness"] = min(p["fitness"], 60.0)
                        agg["train_inj"] += 1
                        agg["train_days_list"].append(days)
            # --- jogos da semana ---
            for _ in range(matches):
                avail = [p for p in players if p["inj"] <= 0 and p["susp"] == 0]
                gks = sorted((p for p in avail if p["line"] == "GK"),
                             key=lambda p: -p["ov"])
                line = sorted((p for p in avail if p["line"] != "GK"),
                              key=lambda p: -p["ov"])
                xi = (gks[:1] + line[:10])
                agg["club_rounds"] += 1
                agg["unavail_per_round"].append(len(players) - len(avail))
                if len(xi) < 11:
                    agg["incomplete"] += 1
                if not gks:
                    agg["no_gk"] += 1
                xi_ov = statistics.mean(p["ov"] for p in xi) if xi else 0
                if best_xi_ov is None:
                    best_xi_ov = xi_ov
                agg["xi_overall_loss"].append(best_xi_ov - xi_ov)
                agg["fatigue_xi"].append(statistics.mean(p["fatigue"] for p in xi) if xi else 0)
                # suspensos cumprem este jogo
                for p in players:
                    if p["susp"] > 0 and p["inj"] <= 0:
                        p["susp"] -= 1
                sent_off = set()
                match_yellows = {}
                # cartões
                base_weights = [CARD_W[p["line"]] * (0.55 + p["work"] / 130.0)
                                * (1.0 + p["fatigue"] / 180.0) for p in xi]
                for _ in range(poisson(rng, yellow_lam)):
                    if not xi:
                        break
                    # cautela do já amarelado no jogo (MatchEngine.pickCardCandidate)
                    weights = [w * (0.25 if match_yellows.get(id(p), 0) >= 1 else 1.0)
                               for w, p in zip(base_weights, xi)]
                    pick = rng.choices(range(len(xi)), weights=weights)[0]
                    p = xi[pick]
                    if id(p) in sent_off:
                        continue
                    agg["yellows"] += 1
                    match_yellows[id(p)] = match_yellows.get(id(p), 0) + 1
                    if match_yellows[id(p)] >= 2:  # 2º amarelo no jogo: expulsa
                        sent_off.add(id(p))
                        agg["reds"] += 1
                        p["susp"] += 1
                        agg["susp_matches"] += 1
                        p["yellows"] = 0
                    else:
                        p["yellows"] += 1
                        if p["yellows"] >= 5:
                            p["susp"] += 1
                            agg["susp_matches"] += 1
                            p["yellows"] = 0
                if xi and rng.random() < red_lam:
                    pick = rng.choices(range(len(xi)), weights=base_weights)[0]
                    p = xi[pick]
                    if id(p) not in sent_off:
                        sent_off.add(id(p))
                        agg["reds"] += 1
                        p["susp"] += 2
                        agg["susp_matches"] += 2
                        p["yellows"] = 0
                # lesões de partida + fadiga do jogo
                for p in xi:
                    final_load = 90 * match_intensity * POS_LOAD[p["line"]] \
                        * (1.25 - p["stamina"] / 200.0)
                    avg_load = final_load / 2
                    age_f = 1.0 + max(0, p["age"] - 30) * 0.05
                    prob = 0.020 * age_f * (1.0 + avg_load / 90.0) * load_factor
                    if rng.random() < min(0.20, prob):
                        r = rng.random()
                        weeks = rng.randint(1, 2) if r < 0.55 else \
                            rng.randint(3, 5) if r < 0.85 else rng.randint(6, 12)
                        days = max(1, math.ceil(weeks * 7 * med_days))
                        p["inj"] = max(p["inj"], float(days))
                        agg["match_inj"] += 1
                        agg["inj_days_list"].append(days)
                    added = round(min(100.0, final_load) * 0.25
                                  * people_intensity * fitness_factor)
                    p["fatigue"] = min(100.0, p["fatigue"] + added)
                    p["acute"] += 90 * 1000
                    p["chronic"] += 90 * 310
            # --- 7 dias: recuperação e relógio da lesão ---
            for p in players:
                age_adj = (23 - p["age"]) * 0.15 if p["age"] < 23 else \
                    -(p["age"] - 29) * 0.35 if p["age"] > 29 else 0.0
                people_rec = max(2, min(10, round(5.0 + (p["stamina"] - 70) * 0.04
                                                  + age_adj * 0.7)))
                train_rec = 2.0 + (quality - 60) * 0.02
                if p["age"] < 23 or p["stamina"] >= 85:
                    train_rec += 0.5
                if p["age"] > 32:
                    train_rec -= 0.5
                train_rec = max(1, min(5, round(train_rec)))
                p["fatigue"] = max(0.0, p["fatigue"] - 7 * (people_rec + train_rec))
                if p["inj"] > 0:
                    lost = min(p["inj"], 7 * med_speed)
                    agg["inj_days"] += lost
                    p["inj"] -= lost
                p["acute"] *= 0.90 ** 7
                p["chronic"] *= 0.975 ** 7
    clubs = len(squads)
    unavail = agg["unavail_per_round"]
    return dict(
        preset=preset_name, qualidade_comissao=quality, congestionado=congested,
        clubes=clubs, rodadas=ROUNDS,
        lesoes_partida_por_clube=round(agg["match_inj"] / clubs, 2),
        lesoes_treino_por_clube=round(agg["train_inj"] / clubs, 2),
        dias_lesao_medio_partida=round(statistics.mean(agg["inj_days_list"]), 1)
        if agg["inj_days_list"] else None,
        dias_lesao_medio_treino=round(statistics.mean(agg["train_days_list"]), 1)
        if agg["train_days_list"] else None,
        dias_perdidos_por_clube=round(agg["inj_days"] / clubs, 1),
        amarelos_por_jogo_clube=round(agg["yellows"] / agg["club_rounds"], 2),
        vermelhos_por_clube=round(agg["reds"] / clubs, 2),
        jogos_suspensao_por_clube=round(agg["susp_matches"] / clubs, 2),
        indisponiveis_por_rodada_media=round(statistics.mean(unavail), 2),
        indisponiveis_p90=sorted(unavail)[int(0.90 * len(unavail))],
        indisponiveis_max=max(unavail),
        xi_incompleto_pct=round(100 * agg["incomplete"] / agg["club_rounds"], 3),
        sem_goleiro_pct=round(100 * agg["no_gk"] / agg["club_rounds"], 3),
        perda_overall_xi_media=round(statistics.mean(agg["xi_overall_loss"]), 2),
        fadiga_xi_media=round(statistics.mean(agg["fatigue_xi"]), 1),
    )


def main():
    squads = load_squads()
    scenarios = []
    for preset in PRESETS:
        scenarios.append(run(squads, preset, 60, False, seed=20261218))
    for quality in (35, 85):
        scenarios.append(run(squads, "equilibrado", quality, False, seed=20261219))
        scenarios.append(run(squads, "pressao_alta", quality, False, seed=20261220))
    # isolamento: auxiliar elite com preparador/médico neutros e vice-versa
    scenarios.append(run(squads, "equilibrado", 60, False, seed=20261223, assistant_quality=85))
    scenarios.append(run(squads, "equilibrado", 85, False, seed=20261224, assistant_quality=60))
    scenarios.append(run(squads, "equilibrado", 60, True, seed=20261221))
    scenarios.append(run(squads, "pressao_alta", 60, True, seed=20261222))
    result = dict(clubes=len(squads), cenarios=scenarios)
    with open(OUT, "w") as f:
        json.dump(result, f, ensure_ascii=False, indent=1)
    for s in scenarios:
        print(s["preset"], "q", s["qualidade_comissao"],
              "cong" if s["congestionado"] else "normal",
              "| lesP", s["lesoes_partida_por_clube"], "lesT", s["lesoes_treino_por_clube"],
              "| dias/clube", s["dias_perdidos_por_clube"],
              "| indisp", s["indisponiveis_por_rodada_media"], "p90", s["indisponiveis_p90"],
              "max", s["indisponiveis_max"],
              "| susp", s["jogos_suspensao_por_clube"],
              "| XIinc%", s["xi_incompleto_pct"], "semGK%", s["sem_goleiro_pct"],
              "| perdaOV", s["perda_overall_xi_media"], "fadigaXI", s["fadiga_xi_media"])


if __name__ == "__main__":
    main()
