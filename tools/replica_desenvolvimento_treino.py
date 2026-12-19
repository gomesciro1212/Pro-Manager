#!/usr/bin/env python3
"""Réplica analítica de desenvolvimento/treino do núcleo Kotlin.

Replica TrainingEngine.developmentMilli, a carga aguda/crônica, a fadiga
semanal (treino + partida - recuperação diária de PeopleEngine e
TrainingEngine) e weeklyInjuryRiskMilli. Não substitui o harness Kotlin
no CI: minutos, moral, lesões de partida e mudanças de potencial são
cenários declarados, não o mundo completo.
"""
import json
import math
import random
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WEEKS_WITH_MINUTES = 44
WEEKS_OFFSEASON = 8
LOAD_POINTS = {"LOW": 35, "MODERATE": 60, "HIGH": 85, "VERY_HIGH": 110}
INTENSITY_FACTOR = {"LOW": 0.7, "MODERATE": 1.0, "HIGH": 1.12, "VERY_HIGH": 1.18}
DECLINE_INTENSITY = {"LOW": 0.9, "MODERATE": 1.0, "HIGH": 1.05, "VERY_HIGH": 1.1}


def rnd(x):
    """roundToInt do Kotlin para os valores usados aqui (metade para cima)."""
    return math.floor(x + 0.5) if x >= 0 else math.ceil(x - 0.5)


def development_milli(age, overall, potential, recent_minutes, intensity="MODERATE",
                      injured=False, fatigue=30, fitness=90, morale=50,
                      staff=60, facilities=3):
    if injured:
        return -10
    if age <= 18:
        age_base = 78.0
    elif age <= 21:
        age_base = 72.0
    elif age <= 24:
        age_base = 52.0
    elif age <= 27:
        age_base = 30.0
    elif age <= 30:
        age_base = 10.0
    elif age <= 32:
        age_base = -12.0
    elif age <= 34:
        age_base = -28.0
    else:
        age_base = -45.0
    share = min(1.0, recent_minutes / 270.0)
    if age_base > 0:
        if overall >= potential + 3:
            headroom = 0.05
        elif overall >= potential:
            headroom = 0.18
        else:
            headroom = min(1.12, max(0.25, 0.25 + (potential - overall) * 0.075))
        minutes_factor = 0.10 + 0.90 * share
        staff_factor = min(1.3, max(0.7, 1 + (staff - 60) * 0.003 + (facilities - 3) * 0.04))
        fatigue_factor = 0.45 if fatigue >= 80 else 0.7 if fatigue >= 65 else 1.0
        if fitness < 55:
            fatigue_factor *= 0.7
        morale_factor = 1 + (morale - 50) * 0.001
        return rnd(age_base * headroom * minutes_factor * staff_factor *
                   INTENSITY_FACTOR[intensity] * fatigue_factor * morale_factor)
    protection = 1.18 - 0.33 * share
    over = min(1.3, 1 + (overall - potential) * 0.04) if overall > potential else 1.0
    staff_factor = min(1.15, max(0.85, 1.05 - (staff - 60) * 0.0015 - (facilities - 3) * 0.02))
    return rnd(age_base * protection * over * staff_factor * DECLINE_INTENSITY[intensity])


def trajectory(age, overall, potential, recent_minutes, years, staff=60,
               facilities=3, intensity="MODERATE", fatigue=30):
    progress = 0
    peak = overall
    reached_age = age if overall >= potential else None
    yearly = []
    for year in range(years):
        start = overall
        for week in range(WEEKS_WITH_MINUTES + WEEKS_OFFSEASON):
            minutes = recent_minutes if week < WEEKS_WITH_MINUTES else 0
            progress += development_milli(age + year, overall, potential, minutes,
                                          intensity, fatigue=fatigue,
                                          staff=staff, facilities=facilities)
            whole = int(progress / 1000) if progress >= 0 else -int(-progress / 1000)
            if whole:
                overall = min(99, max(1, overall + whole))
                progress -= whole * 1000
            peak = max(peak, overall)
            if reached_age is None and overall >= potential:
                reached_age = age + year + (week + 1) / 52
        yearly.append(overall - start)
    return {"final": overall, "peak": peak, "reached_age": reached_age,
            "yearly_delta": yearly, "progress_milli": progress}


def summarize(rows, potentials):
    finals = [r["final"] for r in rows]
    peaks = [r["peak"] for r in rows]
    return {
        "n": len(rows),
        "final_mean": round(statistics.mean(finals), 2),
        "peak_mean": round(statistics.mean(peaks), 2),
        "reach_potential_pct": round(100 * sum(p >= pot for p, pot in zip(peaks, potentials)) / len(rows), 1),
        "reach_potential_minus1_pct": round(100 * sum(p >= pot - 1 for p, pot in zip(peaks, potentials)) / len(rows), 1),
        "overshoot_mean": round(statistics.mean(max(0, p - pot) for p, pot in zip(peaks, potentials)), 2),
        "overshoot_3plus_pct": round(100 * sum(p >= pot + 3 for p, pot in zip(peaks, potentials)) / len(rows), 1),
        "mean_yearly_delta": [round(statistics.mean(r["yearly_delta"][i] for r in rows), 2)
                              for i in range(len(rows[0]["yearly_delta"]))],
    }


def generated_cohort(level, n=6000, seed=20261217):
    rng = random.Random(seed + level)
    mean = {1: 67.5, 2: 70.0, 3: 72.5, 4: 75.0, 5: 77.5}[level]
    rows = []
    for _ in range(n):
        age = rng.choice([15, 16, 17])
        irwin = sum(rng.random() for _ in range(3)) / 3
        potential = rnd(mean + (irwin - 0.5) * 22)
        if rng.random() < 0.003 + 0.004 * level:
            potential += 5 + rng.randrange(6)
        potential = min(92, max(55, potential))
        gap = {15: 18, 16: 15, 17: 12}[age] + rng.randrange(9)
        overall = min(72, max(42, potential - gap), potential - 5)
        rows.append((age, overall, potential))
    return rows


def injury_risk(ratio, intensity, fatigue, fitness, age, coach=60, facilities=3):
    risk = 4.0
    if ratio > 1.15:
        risk += (ratio - 1.15) * 45
    risk += {"LOW": -2, "MODERATE": 0, "HIGH": 6, "VERY_HIGH": 14}[intensity]
    if fatigue > 60:
        risk += (fatigue - 60) * 0.9
    if fitness < 70:
        risk += (70 - fitness) * 0.6
    if age > 30:
        risk += (age - 30) * 1.2
    if age < 18:
        risk += 2
    risk -= (coach - 60) * 0.08
    risk -= facilities - 3
    return min(180, max(1, rnd(risk)))


def load_scenario(name, intensity, matches_per_week, coach=60, facilities=3,
                  age=25, stamina=75, weeks=44, seed=7):
    """Semana repetida: treino na segunda, jogos espaçados, recuperação diária.

    Fadiga de partida: fatigueLoad ~90 (90 min), parcela crônica 0,25 e
    fator de preset neutro ~1,0. Recuperação diária soma PeopleEngine
    (~5) e TrainingEngine (~2), ajustada por idade/stamina/comissão.
    """
    rng = random.Random(seed)
    acute = chronic = 0.0
    fatigue = 20.0
    fitness = 95.0
    injuries = 0
    injury_weeks = 0
    ratios, risks, fatigues = [], [], []
    age_adj = (23 - age) * 0.15 if age < 23 else -(age - 29) * 0.35 if age > 29 else 0
    people_rec = min(10, max(2, rnd(5 + (stamina - 70) * 0.04 + age_adj * 0.7)))
    train_rec = 2 + (coach - 60) * 0.02 + (facilities - 3) * 0.3
    if age < 23 or stamina >= 85:
        train_rec += 0.5
    if age > 32:
        train_rec -= 0.5
    train_rec = min(5, max(1, rnd(train_rec)))
    daily_rec = people_rec + train_rec
    injured_until_week = -1
    for week in range(weeks):
        injured = week <= injured_until_week
        load = 15 if injured else LOAD_POINTS[intensity]
        acute += load * 1000
        chronic += load * 310
        ratio = acute / max(chronic, 260_000)
        if injured:
            fatigue = max(0, fatigue - 8)
            risk = 0
            injury_weeks += 1
        else:
            mitigation = 1 - (coach - 60) * 0.002
            fatigue = min(100, max(0, fatigue + rnd(load * 0.22 * mitigation)))
            risk = injury_risk(ratio, intensity, fatigue, fitness, age, coach, facilities)
            if rng.random() * 1000 < risk:
                injuries += 1
                severity = min(1.6, max(0.7, risk / 50))
                days = min(49, max(4, rnd((5 + rng.randrange(25)) * severity)))
                injured_until_week = week + math.ceil(days / 7)
                fitness = min(fitness, 60)
        ratios.append(ratio)
        risks.append(risk)
        fatigues.append(fatigue)
        # Ciclo segunda->segunda: recuperação da própria segunda (depois
        # do treino), 5 dias até o jogo do fim de semana, jogos, 1 dia
        # de recuperação e o treino seguinte já enxerga a fadiga do jogo
        # quase cheia. São 7 aplicações diárias entre segundas.
        for _ in range(6):
            acute *= 0.90
            chronic *= 0.975
            fatigue = max(0, fatigue - daily_rec)
            cap = 100 - fatigue // 3
            if week > injured_until_week and fitness < cap:
                fitness = min(cap, fitness + (2 if fatigue < 60 else 1))
        if not injured:
            for _ in range(matches_per_week):
                acute += 90_000
                chronic += 90 * 310
                fatigue = min(100, fatigue + rnd(90 * 0.25))
        acute *= 0.90
        chronic *= 0.975
        fatigue = max(0, fatigue - daily_rec)
    return {
        "scenario": name, "intensity": intensity, "matches_per_week": matches_per_week,
        "coach": coach, "facilities": facilities,
        "ratio_mean_last10": round(statistics.mean(ratios[-10:]), 3),
        "ratio_max": round(max(ratios), 3),
        "risk_milli_mean": round(statistics.mean(risks), 1),
        "fatigue_after_training_mean_last10": round(statistics.mean(fatigues[-10:]), 1),
        "fatigue_max": round(max(fatigues), 1),
        "injuries_44w_one_player_seed7": injuries,
        "injury_weeks": injury_weeks,
        "expected_injuries_per_player_44w": round(sum(risks) / 1000, 3),
    }


def main():
    package = json.loads((ROOT / "dados/pacote-v1.json").read_text())
    players = package["players"]
    result = {"assumptions": {
        "weeks_with_scenario_minutes": WEEKS_WITH_MINUTES,
        "offseason_weeks_no_minutes": WEEKS_OFFSEASON,
        "recent_minutes_starter_rotation_none": [270, 135, 0],
        "staff_facilities": {"poor": [45, 2], "neutral": [60, 3], "elite": [85, 5]},
        "intensity": "MODERATE salvo cenário de carga",
        "potential_fixed": True,
    }}

    real_youth = [p for p in players if p["age"] <= 23]
    result["real_youth"] = {
        "n": len(real_youth),
        "age_mean": round(statistics.mean(p["age"] for p in real_youth), 2),
        "overall_mean": round(statistics.mean(p["overall"] for p in real_youth), 2),
        "potential_mean": round(statistics.mean(p["potential"] for p in real_youth), 2),
        "gap_mean": round(statistics.mean(p["potential"] - p["overall"] for p in real_youth), 2),
        "scenarios_to_age_27": {},
    }
    for label, minutes, staff, fac in [
        ("starter_neutral", 270, 60, 3), ("rotation_neutral", 135, 60, 3),
        ("no_minutes_neutral", 0, 60, 3), ("starter_poor", 270, 45, 2),
        ("starter_elite", 270, 85, 5), ("rotation_elite", 135, 85, 5),
    ]:
        rows = [trajectory(p["age"], p["overall"], p["potential"], minutes,
                           max(1, 27 - p["age"]), staff, fac) for p in real_youth]
        # mean_yearly_delta mistura idades iniciais; mantém só até o menor horizonte
        horizon = min(len(r["yearly_delta"]) for r in rows)
        for r in rows:
            r["yearly_delta"] = r["yearly_delta"][:horizon]
        result["real_youth"]["scenarios_to_age_27"][label] = summarize(
            rows, [p["potential"] for p in real_youth])

    result["generated_youth"] = {}
    for level in (1, 3, 5):
        cohort = generated_cohort(level)
        entry = {
            "n": len(cohort),
            "overall_mean": round(statistics.mean(c[1] for c in cohort), 2),
            "potential_mean": round(statistics.mean(c[2] for c in cohort), 2),
            "potential_85plus_pct": round(100 * sum(c[2] >= 85 for c in cohort) / len(cohort), 2),
            "potential_88plus_pct": round(100 * sum(c[2] >= 88 for c in cohort) / len(cohort), 2),
            "scenarios_to_age_24": {},
        }
        staff, fac = {1: (45, 2), 3: (60, 3), 5: (85, 5)}[level]
        for label, minutes in [("starter", 270), ("rotation", 135), ("no_minutes", 0)]:
            rows = [trajectory(age, ovr, pot, minutes, 24 - age, staff, fac)
                    for age, ovr, pot in cohort]
            horizon = min(len(r["yearly_delta"]) for r in rows)
            for r in rows:
                r["yearly_delta"] = r["yearly_delta"][:horizon]
            entry["scenarios_to_age_24"][label] = summarize(rows, [c[2] for c in cohort])
        result["generated_youth"][f"academy_level_{level}"] = entry

    veterans = [p for p in players if p["age"] >= 31]
    result["real_veterans_31plus"] = {
        "n": len(veterans),
        "overall_mean": round(statistics.mean(p["overall"] for p in veterans), 2),
        "scenarios_3_years": {},
    }
    for label, minutes, staff, fac in [
        ("starter_neutral", 270, 60, 3), ("rotation_neutral", 135, 60, 3),
        ("no_minutes_neutral", 0, 60, 3), ("starter_elite", 270, 85, 5),
    ]:
        rows = [trajectory(p["age"], p["overall"], p["potential"], minutes, 3, staff, fac)
                for p in veterans]
        result["real_veterans_31plus"]["scenarios_3_years"][label] = {
            "final_mean": round(statistics.mean(r["final"] for r in rows), 2),
            "mean_delta_3y": round(statistics.mean(r["final"] - p["overall"]
                                                   for r, p in zip(rows, veterans)), 2),
            "mean_yearly_delta": [round(statistics.mean(r["yearly_delta"][i] for r in rows), 2)
                                  for i in range(3)],
            "decline_4plus_pct": round(100 * sum(r["final"] <= p["overall"] - 4
                                                 for r, p in zip(rows, veterans)) / len(rows), 1),
        }

    result["load_scenarios"] = [
        load_scenario("normal_moderate_1_match", "MODERATE", 1),
        load_scenario("congested_moderate_2_matches", "MODERATE", 2),
        load_scenario("high_1_match", "HIGH", 1),
        load_scenario("very_high_1_match", "VERY_HIGH", 1),
        load_scenario("very_high_2_matches", "VERY_HIGH", 2),
        load_scenario("very_high_2_matches_elite_staff", "VERY_HIGH", 2, coach=85, facilities=5),
        load_scenario("very_high_2_matches_poor_staff", "VERY_HIGH", 2, coach=45, facilities=2),
        load_scenario("low_1_match", "LOW", 1),
    ]

    out = ROOT / "tools/replica-desenvolvimento-resultado.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
