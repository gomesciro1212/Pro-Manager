#!/usr/bin/env python3
"""Réplica analítica da diretoria (BoardEngine + coordenador) na base v1.

Gera os objetivos dos 170 clubes com as entradas que o coordenador monta
(força = média arredondada do melhor XI por overall, pares da liga,
reputação do pacote, receita semanal proxy do ManagementEngine, folha de
jogadores + comissão inicial estimada, caixa inicial, academia do pacote,
jovens reais ≤20 + fornada inicial e familiaridade inicial 50) e simula
temporadas por força com ruído declarado:

- partidas de ida/volta (MLS: 34 jogos contra pares sorteados com
  reposição ponderada igual; Brasileirão: liga + um Estadual provisório
  de 6 pela rotação canônica, só para o objetivo estadual/resultados);
- probabilidade de vitória/empate/derrota derivada dos pontos esperados
  que o próprio coordenador usa (1,35 + 0,045×diferença de força
  ± mando, clamp 0,25–2,70) com empate base de 25% ajustado para a
  média bater; o ruído é só o resultado, força não muda na temporada;
- avaliações a cada período (10 Europa/MLS, 12 Brasil) com resultados,
  humor da torcida pela fórmula do coordenador, moral neutra 50 e saúde
  financeira estável; objetivos resolvidos no fim (estadual no período 3);
- valores finais dos objetivos não esportivos por cenário declarado:
  folha/receita sem mudança (ninguém vende para cumprir), caixa final =
  caixa inicial + resultado anual esperado da réplica de economia
  (patrocínio+bilheteria+prêmio da posição simulada−custos, sem
  transferências), minutos de jovens pela alocação esperada por overall
  com ruído lognormal σ=0,45, familiaridade +4/semana (treino+partida)
  até 100 mantendo o preset.

Entrevista: efeitos lidos de BoardEngine.kt. Cenários: neutra (2ª opção
de cada pergunta), confiança máxima, paciência máxima e ambição máxima
(maior ambição+orçamento+torcida). A simulação de confiança usa a neutra
para todos os clubes (CPU não responde entrevista no mundo; é o teto de
proteção do usuário) e também sem entrevista.

Variantes de calibração: "antes" reproduz o desenho encontrado;
"depois" aplica os ajustes registrados no relatório (objetivo financeiro
relativo, estágio de playoff da Championship por rodadas vencidas,
escala da entrevista e limiar de pressão alcançável). Saída em tools/replica-diretoria-resultado.json.
Prova final continua sendo o harness multi-ano no CI.
"""
import collections
import json
import math
import random
import re
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = json.loads((ROOT / "dados/pacote-v1.json").read_text())
BOARD_SRC = (ROOT / "repo/core/src/main/kotlin/com/kaiser/promanager/core/"
             "board/BoardEngine.kt").read_text()

SEASONS_PER_LEAGUE = 300
SEED = 20261217

PRIZES = {
    "premier_league": (27_000_000, 1_000_000, 10_000_000),
    "championship": (9_000_000, 250_000, 2_000_000),
    "la_liga": (9_000_000, 300_000, 4_000_000),
    "bundesliga": (6_000_000, 300_000, 4_000_000),
    "serie_a": (34_000_000, 300_000, 4_000_000),
    "ligue_1": (11_000_000, 500_000, 5_000_000),
    "brasileirao": (11_000_000, 400_000, 5_000_000),
    "mls": (2_500_000, 50_000, 1_500_000),
}
PLAYOFF_SPOTS = {"championship": 4, "mls": 16}


def trunc_div(a, b):
    q = abs(a) // abs(b)
    return q if (a < 0) == (b < 0) else -q


def clamp(v, lo, hi):
    return max(lo, min(hi, v))


def quantile(vals, p):
    vals = sorted(vals)
    if not vals:
        return None
    pos = p * (len(vals) - 1)
    lo = int(pos)
    hi = min(lo + 1, len(vals) - 1)
    return vals[lo] + (vals[hi] - vals[lo]) * (pos - lo)


def staff_wage(base, quality):
    raw = base * (quality * quality * 1000 // 3600) // 1000
    return max(250, (raw + 25) // 50 * 50)


SCOUT_WAGE = [600, 1200, 2200, 3600, 5500]


def commission_weekly(rep, academy_level):
    facilities = (5 if rep >= 80 else 4 if rep >= 68 else 3 if rep >= 54
                  else 2 if rep >= 40 else 1)
    total = (
        staff_wage(4500, min(100, 32 + rep * 55 // 100 + facilities * 2))
        + staff_wage(2600, min(100, 30 + rep * 50 // 100 + facilities * 2))
        + staff_wage(3000, 30 + rep * 55 // 100)
        + staff_wage(1900, 28 + rep * 55 // 100)
        + staff_wage(3000, min(100, 30 + rep * 55 // 100 + academy_level * 2))
    )
    level = 4 if rep >= 85 else 3 if rep >= 70 else 2 if rep >= 55 else 1
    for i in range(level):
        scout_level = level if i == 0 else max(1, level - 1)
        total += SCOUT_WAGE[scout_level - 1] * 1100 // 1000
    return total


def academy_weekly(rep, level):
    base = {1: 2000, 2: 5000, 3: 12000, 4: 28000, 5: 60000}[level]
    return base * (50 + rep) // 100 + level * level * 400


# ---------------------------------------------------------------- entrevista
def interview_catalog():
    seg = BOARD_SRC[BOARD_SRC.index("fun interviewQuestions"):
                    BOARD_SRC.index("private fun option(")]
    # Perguntas na ordem; opções dentro de cada BoardInterviewQuestion.
    questions = []
    for qpart in re.split(r"BoardInterviewQuestion\(", seg)[1:]:
        qid = re.search(r'id = "([^"]+)"', qpart).group(1)
        options = []
        for opart in re.split(r"\boption\(", qpart)[1:]:
            m = re.match(r'\s*"([^"]+)"', opart)
            if not m:
                continue
            vals = {}
            for key, name in [("conf", "confidence"), ("patience", "patience"),
                              ("ambition", "ambition"),
                              ("budgetWeeks", "budgetWeeks"),
                              ("fans", "fans"), ("morale", "morale"),
                              ("stateTarget", "stateTarget")]:
                mm = re.search(rf"\b{key}\s*=\s*(-?\d+)", opart[:600])
                vals[name] = int(mm.group(1)) if mm else 0
            options.append({"id": m.group(1), **vals})
        questions.append({"id": qid, "options": options})
    return questions


CATALOG = interview_catalog()
BASE_QUESTIONS = [q for q in CATALOG if q["id"] != "state_championship"]
STATE_QUESTION = next(q for q in CATALOG if q["id"] == "state_championship")


def interview_totals(choose, brazilian=False, variant="antes"):
    questions = BASE_QUESTIONS + ([STATE_QUESTION] if brazilian else [])
    totals = collections.Counter()
    chosen = []
    for q in questions:
        opt = choose(q["options"])
        chosen.append(opt["id"])
        for k, v in opt.items():
            if k not in ("id", "stateTarget"):
                totals[k] += v
    if variant == "depois":
        # Escala registrada: confiança e paciência de cada opção valem
        # metade (truncando para zero por opção), o resto não muda.
        totals = collections.Counter()
        for q in questions:
            opt = choose(q["options"])
            for k, v in opt.items():
                if k in ("id", "stateTarget"):
                    continue
                totals[k] += trunc_div(v, 2) if k in ("confidence", "patience") else v
    return dict(totals), chosen


INTERVIEW_SCENARIOS = {
    "neutra": lambda opts: opts[1],
    "confianca_maxima": lambda opts: max(
        opts, key=lambda o: (o["confidence"], o["patience"])),
    "paciencia_maxima": lambda opts: max(
        opts, key=lambda o: (o["patience"], o["confidence"])),
    "ambicao_maxima": lambda opts: max(
        opts, key=lambda o: (o["ambition"] + o["budgetWeeks"] + o["fans"],
                             o["confidence"])),
}


# ------------------------------------------------------------------- clubes
clubs = {c["id"]: c for c in PKG["clubs"]}
players_by_club = collections.defaultdict(list)
for p in PKG["players"]:
    if p["clubId"]:
        players_by_club[p["clubId"]].append(p)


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
    rows = []
    for league in PKG["leagues"]:
        lid, ids = league["id"], league["clubIds"]
        n = len(ids)
        strengths = {}
        for cid in ids:
            top = sorted((p["overall"] for p in players_by_club[cid]),
                         reverse=True)[:11]
            strengths[cid] = math.floor(sum(top) / len(top) + 0.5)
        for cid in ids:
            c = clubs[cid]
            rep = c["reputation"]
            own = strengths[cid]
            peers = [v for k, v in strengths.items() if k != cid]
            raw_rank = (1 + sum(x > own for x in peers)
                        + sum(x == own for x in peers) // 2)
            expected = clamp(raw_rank - trunc_div(rep - 60, 20), 1, n)
            tolerance = max(1, n // 8)
            league_target = min(expected + tolerance, n - 1 if n >= 4 else n)
            league_stretch = max(1, expected - tolerance)
            revenue = max(c["sponsorWeeklyIncomeEur"] * 5 // 2,
                          c["operatingCostWeeklyEur"] * 10 // 3,
                          rep * 1500)
            wage = (sum(p["weeklyWageEur"] for p in players_by_club[cid])
                    + commission_weekly(rep, c["academyLevel"]))
            ratio = wage * 1000 // revenue
            youth_real = sum(p["age"] <= 20 for p in players_by_club[cid])
            intake = [0, 4, 5, 6, 7, 8][c["academyLevel"]]
            investment = ({1: 2000, 2: 5000, 3: 12000, 4: 28000,
                           5: 60000}[c["academyLevel"]]
                          * (50 + rep) // 100)
            if investment >= 40000:
                intake += 1
            if len(players_by_club[cid]) < 20:
                intake += 2
            elif len(players_by_club[cid]) < 23:
                intake += 1
            youth_size = min(24, youth_real + intake)
            base_youth = 900 + c["academyLevel"] * 450
            youth_target = (450 if youth_size == 0 else
                            base_youth * 2 // 3 if youth_size < 6
                            else base_youth)
            games = 34 if lid == "mls" else 2 * (n - 1)
            rows.append({
                "league": lid, "club": cid, "name": c["name"], "rep": rep,
                "strength": own, "raw_rank": raw_rank, "expected": expected,
                "league_size": n, "league_target": league_target,
                "league_stretch": league_stretch, "revenue": revenue,
                "wage": wage, "ratio": ratio, "cash": c["initialCashEur"],
                "academy": c["academyLevel"], "youth_size": youth_size,
                "youth_target": youth_target,
                "youth_minutes_expected": expected_youth_minutes(
                    players_by_club[cid], games + (5 if lid == "brasileirao" else 0)),
                "confidence0": clamp(55 + trunc_div(rep - 50, 10), 40, 70),
                "patience0": clamp(75 - trunc_div(rep - 50, 2), 35, 85),
                "ambition0": clamp((rep * 4 + 100) // 5, 20, 95),
            })
    return rows


ROWS = build_rows()
BY_CLUB = {r["club"]: r for r in ROWS}
LEAGUES = {lg["id"]: lg["clubIds"] for lg in PKG["leagues"]}

# Estadual provisório canônico: estadual i = índices (2i+3j) mod 20.
BRAZIL_IDS = LEAGUES["brasileirao"]
ESTADUAIS = [[BRAZIL_IDS[(2 * i + 3 * j) % 20] for j in range(6)]
             for i in range(8)]
ESTADUAL_OF = {}
for group in ESTADUAIS:
    for cid in group:
        ESTADUAL_OF.setdefault(cid, group)


def objectives_for(row, variant):
    """(kind, target, stretch, weight, higher_is_better) como no núcleo."""
    lid = row["league"]
    has_extra = lid in PLAYOFF_SPOTS or lid == "brasileirao"
    objs = [("league", row["league_target"], row["league_stretch"],
             40 if has_extra else 50, False)]
    if lid == "brasileirao":
        group = ESTADUAL_OF[row["club"]]
        peers = [BY_CLUB[c]["strength"] for c in group if c != row["club"]]
        raw = (1 + sum(x > row["strength"] for x in peers)
               + sum(x == row["strength"] for x in peers) // 2)
        exp = clamp(raw - trunc_div(row["rep"] - 60, 20), 1, 6)
        objs.append(("state", min(exp + 1, 5), max(1, exp - 1), 15, False))
    if lid in PLAYOFF_SPOTS:
        spots = PLAYOFF_SPOTS[lid]
        if row["expected"] <= spots + 3:
            strong = row["expected"] <= max(1, spots // 2)
            objs.append(("playoff", 2 if strong else 1,
                         3 if strong else 2, 15, True))
    if variant == "depois" or row["ratio"] > 650:
        if variant == "antes":
            objs.append(("finance_wage", 650, 600, 20, False))
        else:
            # Ajuste registrado: objetivo financeiro é sempre a razão
            # folha/receita — reduzir 2,5 p.p. (superar: 5) quem está
            # acima de 65%; quem já está saudável mantém a razão atual
            # com folga de 2,5 p.p. até o teto de 65% (superar: melhorar
            # a razão, sem passar de 60% como piso de superação). Caixa
            # inicial inclui o orçamento de transferência e não vira
            # meta de retenção.
            if row["ratio"] > 650:
                target = row["ratio"] - 25
                stretch = row["ratio"] - 50
            else:
                target = min(650, row["ratio"] + 25)
                stretch = min(600, row["ratio"])
            if stretch >= target:
                stretch = target - 25
            objs.append(("finance_wage", target, stretch, 20, False))
    else:
        cushion = 4 * row["revenue"]
        target = max(row["cash"], cushion)
        objs.append(("finance_cash", target, target + cushion, 20, True))
    objs.append(("youth", row["youth_target"],
                 row["youth_target"] * 3 // 2, 15, True))
    objs.append(("identity", 65, 75, 10, True))
    return objs


def status_of(obj, value):
    _, target, stretch, _, higher = obj
    if higher:
        return "exceeded" if value >= stretch else \
            "met" if value >= target else "failed"
    return "exceeded" if value <= stretch else \
        "met" if value <= target else "failed"


# ---------------------------------------------------------------- avaliação
class Board:
    def __init__(self, row, interview=None, variant="antes"):
        self.variant = variant
        self.confidence = row["confidence0"]
        self.patience = row["patience0"]
        self.fans = 55
        if interview:
            self.confidence = clamp(self.confidence + interview.get("confidence", 0), 0, 100)
            self.patience = clamp(self.patience + interview.get("patience", 0), 0, 100)
            self.fans = clamp(self.fans + interview.get("fans", 0), 0, 100)
        self.pressure = 0  # 0 estável, 1 aviso, 2 ultimato, 3 restrição, 4 demissão
        self.ultimatum_deadline = None
        self.ultimatum_min = None
        self.ever_warning = False
        self.dismissed_at = None

    def evaluate(self, period, results=None, resolved=()):
        """Réplica de BoardEngine.evaluate (sinais usados na simulação)."""
        confidence_before_period = self.confidence
        if results is not None:
            matches, points, expected_milli = results
            if matches >= 3:
                diff_per_match = trunc_div(points * 1000 - expected_milli, matches)
                delta = clamp(trunc_div(diff_per_match, 90), -8, 8)
                if delta < 0:
                    delta = trunc_div(delta * (100 - self.patience // 3), 100)
                self.confidence = clamp(self.confidence + delta, 0, 100)
                if delta <= -4:
                    self.patience = clamp(self.patience - 1, 0, 100)
                    self.fans = clamp(self.fans - 3, 0, 100)
                elif delta >= 4:
                    self.patience = clamp(self.patience + 1, 0, 100)
                    self.fans = clamp(self.fans + 2, 0, 100)
                # Humor da torcida do coordenador + moral neutra 50.
                fan_signal = clamp(25 + int(points * 1000 / (matches * 3)) * 55 // 1000, 0, 100)
                mood = (2 if fan_signal >= 75 else 1 if fan_signal >= 65
                        else -3 if fan_signal <= 25 else -1 if fan_signal <= 35
                        else 0)
                self.confidence = clamp(self.confidence + mood, 0, 100)
                self.fans = clamp(self.fans + clamp(fan_signal - self.fans, -5, 5), 0, 100)
        for obj, status in resolved:
            kind, _, _, weight, _ = obj
            delta = (max(4, weight // 6) if status == "exceeded" else
                     max(2, weight // 10) if status == "met" else
                     -max(3, weight // 5))
            patience_delta = (max(3, weight // 5) if status == "exceeded" else
                              max(2, weight // 8) if status == "met" else
                              -max(3, weight // 5))
            self.confidence = clamp(self.confidence + delta, 0, 100)
            self.patience = clamp(self.patience + patience_delta, 0, 100)
        # Memória (só periódica; aqui toda avaliação é periódica, com os
        # objetivos do fim resolvidos na última).
        diff = 50 - confidence_before_period
        if diff >= 10 or diff <= -10:
            self.confidence = clamp(
                self.confidence + clamp(trunc_div(diff, 8), -3, 3), 0, 100)
        # Escada de pressão: um degrau por avaliação.
        if self.variant == "antes":
            warning = 42 - self.patience // 4
            bands = (10, 18, 26)
        else:
            # Ajuste registrado: limiar alcançável e degraus mais curtos;
            # antes, paciência ≥64 tornava a demissão matematicamente
            # impossível (limiar de demissão ≤0).
            warning = 64 - self.patience // 4
            bands = (7, 13, 19)
        desired = (0 if self.confidence >= warning else
                   1 if self.confidence >= warning - bands[0] else
                   2 if self.confidence >= warning - bands[1] else
                   3 if self.confidence >= warning - bands[2] else 4)
        ultimatum_expired = (self.pressure == 2
                             and self.ultimatum_deadline is not None
                             and period > self.ultimatum_deadline
                             and self.confidence < (self.ultimatum_min or 10**9))
        ultimatum_met = (self.pressure == 2
                         and self.ultimatum_min is not None
                         and self.confidence >= self.ultimatum_min)
        if ultimatum_expired:
            new = min(self.pressure + 1, 4)
        elif desired > self.pressure:
            new = self.pressure + 1
        elif ultimatum_met:
            new = max(self.pressure - 1, 0)
        elif desired < self.pressure and self.confidence >= warning + 8:
            new = self.pressure - 1
        else:
            new = self.pressure
        if new != self.pressure:
            self.pressure = new
            if new == 2:
                self.ultimatum_deadline = period + 2  # 45 dias ≈ 2 períodos
                self.ultimatum_min = clamp(warning + 5, 0, 100)
            else:
                self.ultimatum_deadline = None
                self.ultimatum_min = None
        self.ever_warning = self.ever_warning or self.pressure >= 1
        if self.pressure >= 4 and self.dismissed_at is None:
            self.dismissed_at = period


def expected_points_milli(own, opp, home):
    return clamp(1350 + (own - opp) * 45 + (180 if home else -80), 250, 2700)


_MATCH_PROBS = {}


def match_points(rng, own, opp, home, strength_shift=0):
    """Pontos do mandante/visitante a partir dos pontos esperados."""
    key = (own - opp + strength_shift)
    probs = _MATCH_PROBS.get(key)
    if probs is None:
        exp_home = expected_points_milli(own + strength_shift, opp, True) / 1000
        exp_away = expected_points_milli(opp, own + strength_shift, False) / 1000
        # Empate base 25%, ajustado para a soma dos esperados fechar.
        p_draw = clamp(0.25 + (exp_home + exp_away - 2.7) * 0.1, 0.12, 0.34)
        p_home = clamp((exp_home - p_draw) / 3, 0.02, 0.92)
        p_away = clamp((exp_away - p_draw) / 3, 0.02, 0.92)
        total = p_home + p_draw + p_away
        probs = (p_home / total, (p_home + p_draw) / total)
        _MATCH_PROBS[key] = probs
    r = rng.random()
    if r < probs[0]:
        return 3, 0
    if r < probs[1]:
        return 1, 1
    return 0, 3


def annual_cash_result(row, position):
    c = clubs[row["club"]]
    n = row["league_size"]
    home = 17 if row["league"] == "mls" else n - 1
    if row["league"] == "brasileirao":
        home += 2.5
    occupancy = clamp(0.50 + row["rep"] * 0.004, 0.25, 0.98)
    tickets = (int((c["stadiumCapacity"] or 12000) * occupancy)
               * (c["ticketPriceEur"] or (8 + row["rep"] // 3)) * home)
    base, step, bonus = PRIZES[row["league"]]
    prize = base + (n - position) * step + (bonus if position == 1 else 0)
    if row["league"] == "brasileirao":
        prize += 300_000 + 2.5 * 100_000
    costs = (row["wage"] + academy_weekly(row["rep"], row["academy"])
             + c["operatingCostWeeklyEur"]) * 52
    return c["sponsorWeeklyIncomeEur"] * 52 + tickets + prize - costs


def playoff_stage(lid, position, rng, variant):
    if lid == "championship":
        if variant == "antes":
            # Mapeamento encontrado: entrante já é semifinalista (2),
            # finalista 3, campeão da liga/vencedor do playoff 4; o 2º
            # colocado, promovido direto, não entra e vale 0.
            if position == 1:
                return 4
            if position == 2:
                return 0
            if position > 6:
                return 0
            r = rng.random()
            return 4 if r < 0.25 else 3 if r < 0.5 else 2
        # Ajuste registrado: estágio por rodadas vencidas + acesso direto
        # como topo da escala do formato (1 classificou, 2 final,
        # 3 acesso).
        if position <= 2:
            return 3
        if position > 6:
            return 0
        r = rng.random()
        return 3 if r < 0.25 else 2 if r < 0.5 else 1
    if lid == "mls":
        if position > 16:
            return 0
        # Sobrevivência por rodada ~50% ajustada pelo seed.
        p = clamp(0.62 - position * 0.012, 0.35, 0.62)
        stage = 1
        for target in (2, 3, 4):
            # Quartas não mudam o estágio; semifinal/final/título sim.
            if rng.random() < p:
                stage = target
            else:
                break
        return stage
    return 0


_OBJECTIVES_CACHE = {}
_INTERVIEW_CACHE = {}
_CASH_CACHE = {}


def simulate(variant, interview_mode, strength_shift=0, seasons=SEASONS_PER_LEAGUE):
    rng = random.Random(SEED + hash((variant, interview_mode, strength_shift)) % 100000)
    stats = collections.Counter()
    objective_stats = collections.defaultdict(collections.Counter)
    final_confidence = []
    final_patience = []
    league_objective_by_league = collections.defaultdict(collections.Counter)
    objective_by_league_kind = collections.defaultdict(collections.Counter)
    for lid, ids in LEAGUES.items():
        periods = 12 if lid == "brasileirao" else 10
        for _ in range(seasons):
            # Tabela e resultados por período.
            points = {cid: 0 for cid in ids}
            period_results = {cid: [[0, 0, 0] for _ in range(periods)]
                              for cid in ids}
            fixtures = []
            if lid == "mls":
                for cid in ids:
                    for _ in range(17):
                        opp = rng.choice([c for c in ids if c != cid])
                        fixtures.append((cid, opp))
            else:
                for i, home in enumerate(ids):
                    for away in ids[i + 1:]:
                        fixtures.append((home, away))
                        fixtures.append((away, home))
            rng.shuffle(fixtures)
            for idx, (home, away) in enumerate(fixtures):
                period = min(periods - 1, idx * periods // len(fixtures))
                if lid == "brasileirao":
                    period = 3 + min(8, idx * 9 // len(fixtures))
                hp, ap = match_points(
                    rng, BY_CLUB[home]["strength"], BY_CLUB[away]["strength"],
                    True)
                points[home] += hp
                points[away] += ap
                for cid, pts, is_home in ((home, hp, True), (away, ap, False)):
                    opp = away if is_home else home
                    rec = period_results[cid][period]
                    rec[0] += 1
                    rec[1] += pts
                    rec[2] += expected_points_milli(
                        BY_CLUB[cid]["strength"], BY_CLUB[opp]["strength"],
                        is_home)
            standings = sorted(ids, key=lambda c: (-points[c], c))
            position = {cid: clamp(i + 1 + round(-strength_shift * 0.8),
                                   1, len(ids))
                        for i, cid in enumerate(standings)}
            # Estadual provisório (posição final simplificada por força+ruído).
            state_position = {}
            if lid == "brasileirao":
                for group in ESTADUAIS:
                    scored = sorted(
                        group,
                        key=lambda c: -(BY_CLUB[c]["strength"]
                                        + rng.gauss(0, 4)))
                    for i, cid in enumerate(scored):
                        state_position.setdefault(cid, i + 1)
            for cid in ids:
                row = BY_CLUB[cid]
                objs = _OBJECTIVES_CACHE.setdefault(
                    (variant, cid), objectives_for(row, variant))
                values = {}
                for obj in objs:
                    kind = obj[0]
                    if kind == "league":
                        values[kind] = position[cid]
                    elif kind == "state":
                        values[kind] = state_position[cid]
                    elif kind == "playoff":
                        values[kind] = playoff_stage(
                            lid, position[cid], rng, variant)
                    elif kind == "finance_wage":
                        values[kind] = int(row["ratio"]
                                           * rng.lognormvariate(-0.02, 0.04))
                    elif kind == "finance_cash":
                        values[kind] = (row["cash"]
                                        + _CASH_CACHE.setdefault(
                                            (cid, position[cid]),
                                            annual_cash_result(row, position[cid]))
                                        - int(0.6 * clubs[cid]["transferBudgetEur"]))
                    elif kind == "youth":
                        values[kind] = int(row["youth_minutes_expected"]
                                           * rng.lognormvariate(0, 0.45))
                    elif kind == "identity":
                        values[kind] = 100  # preset mantido, +4/semana
                interview = None
                if interview_mode == "neutra":
                    interview = _INTERVIEW_CACHE.setdefault(
                        (variant, lid == "brasileirao"),
                        interview_totals(
                            INTERVIEW_SCENARIOS["neutra"],
                            brazilian=(lid == "brasileirao"),
                            variant=variant)[0])
                board = Board(row, interview, variant)
                for period in range(periods):
                    resolved = []
                    if lid == "brasileirao" and period == 2:
                        resolved = [(o, status_of(o, values[o[0]]))
                                    for o in objs if o[0] == "state"]
                    if period == periods - 1:
                        resolved = [(o, status_of(o, values[o[0]]))
                                    for o in objs if o[0] != "state"]
                    rec = period_results[cid][period]
                    focal_points = max(
                        0.0, rec[1] - rec[0] * abs(strength_shift) * 0.045)
                    board.evaluate(
                        period, (rec[0], focal_points, rec[2]), resolved)
                    if board.dismissed_at is not None:
                        break
                stats["club_seasons"] += 1
                stats["dismissed"] += board.dismissed_at is not None
                stats["ever_warning"] += board.ever_warning
                stats["final_pressure_" + str(board.pressure)] += 1
                final_confidence.append(board.confidence)
                final_patience.append(board.patience)
                for obj in objs:
                    st = status_of(obj, values[obj[0]])
                    objective_stats[obj[0]][st] += 1
                    objective_stats[obj[0]]["total"] += 1
                    objective_by_league_kind[(lid, obj[0])][st] += 1
                    objective_by_league_kind[(lid, obj[0])]["total"] += 1
                    if obj[0] == "league":
                        league_objective_by_league[lid][st] += 1
                        league_objective_by_league[lid]["total"] += 1
    total = stats["club_seasons"]
    return {
        "club_seasons": total,
        "dismissed_share": stats["dismissed"] / total,
        "ever_warning_share": stats["ever_warning"] / total,
        "final_pressure": {str(i): stats["final_pressure_" + str(i)] / total
                           for i in range(5)},
        "confidence_mean": statistics.mean(final_confidence),
        "confidence_p10_p50_p90": [quantile(final_confidence, p)
                                   for p in (0.1, 0.5, 0.9)],
        "patience_mean": statistics.mean(final_patience),
        "objectives": {
            kind: {st: c[st] / c["total"]
                   for st in ("exceeded", "met", "failed")}
            for kind, c in sorted(objective_stats.items())
        },
        "objectives_failed_share": (
            sum(c["failed"] for c in objective_stats.values())
            / sum(c["total"] for c in objective_stats.values())),
        "objective_by_league_kind": {
            f"{lid}:{kind}": {st: c[st] / c["total"]
                               for st in ("exceeded", "met", "failed")}
            for (lid, kind), c in sorted(objective_by_league_kind.items())
        },
        "league_objective_by_league": {
            lid: {st: c[st] / c["total"] for st in ("exceeded", "met", "failed")}
            for lid, c in sorted(league_objective_by_league.items())
        },
    }


def objective_inventory(variant):
    inv = {}
    for lid in LEAGUES:
        rows = [r for r in ROWS if r["league"] == lid]
        inv[lid] = {
            "clubs": len(rows),
            "strength_min_med_max": [min(r["strength"] for r in rows),
                                     statistics.median(r["strength"] for r in rows),
                                     max(r["strength"] for r in rows)],
            "league_target_minus_raw_rank_mean": statistics.mean(
                r["league_target"] - r["raw_rank"] for r in rows),
            "league_stretch_gap_mean": statistics.mean(
                r["raw_rank"] - r["league_stretch"] for r in rows),
            "finance_wage_objective_clubs": sum(r["ratio"] > 650 for r in rows),
            "wage_ratio_median": statistics.median(r["ratio"] for r in rows),
            "youth_target_median": statistics.median(
                r["youth_target"] for r in rows),
            "youth_expected_meets_target_clubs": sum(
                r["youth_minutes_expected"] >= r["youth_target"] for r in rows),
        }
    wage_rows = [r for r in ROWS if r["ratio"] > 650]
    inv["world"] = {
        "clubs": len(ROWS),
        "finance_wage_objective_clubs": len(wage_rows),
        "wage_ratio_p10_p50_p90": [quantile([r["ratio"] for r in ROWS], p)
                                   for p in (0.1, 0.5, 0.9)],
        "wage_cut_needed_to_650_median_max": [
            statistics.median([(r["ratio"] - 650) / r["ratio"]
                               for r in wage_rows]),
            max((r["ratio"] - 650) / r["ratio"] for r in wage_rows)],
        "cash_objective_clubs": len(ROWS) - len(wage_rows),
        "identity_target_stretch": [65, 75],
        "identity_weeks_to_stretch_from_30_at_plus4": math.ceil((75 - 30) / 4),
        "championship_playoff_objective_clubs": sum(
            1 for r in ROWS if r["league"] == "championship"
            and r["expected"] <= PLAYOFF_SPOTS["championship"] + 3),
        "mls_playoff_objective_clubs": sum(
            1 for r in ROWS if r["league"] == "mls"
            and r["expected"] <= PLAYOFF_SPOTS["mls"] + 3),
    }
    return inv


def main():
    result = {
        "scenario": {
            "seasons_per_league": SEASONS_PER_LEAGUE,
            "seed": SEED,
            "noise": "resultado por pontos esperados do coordenador; "
                     "força fixa; moral 50; saúde financeira estável; "
                     "folha sem mudança; caixa sem transferências",
        },
        "interview": {},
        "inventory": objective_inventory("antes"),
        "simulation": {},
    }
    for name, choose in INTERVIEW_SCENARIOS.items():
        for variant in ("antes", "depois"):
            totals, chosen = interview_totals(choose, variant=variant)
            totals_br, _ = interview_totals(choose, brazilian=True,
                                            variant=variant)
            result["interview"][f"{name}_{variant}"] = {
                "totals": totals, "totals_brazilian": totals_br,
                "chosen": chosen,
            }
    for variant in ("antes", "depois"):
        for mode in ("sem_entrevista", "neutra"):
            result["simulation"][f"{variant}_{mode}"] = simulate(variant, mode)
        # Treinador ruim: força efetiva 4 pontos abaixo do elenco em todo
        # jogo (resultados contra o esperado), entrevista neutra.
        result["simulation"][f"{variant}_neutra_treinador_menos4"] = simulate(
            variant, "neutra", strength_shift=-4)
        result["simulation"][f"{variant}_neutra_treinador_menos8"] = simulate(
            variant, "neutra", strength_shift=-8)
    out = ROOT / "tools/replica-diretoria-resultado.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=1))
    print(f"clubes={len(ROWS)} temporadas/liga={SEASONS_PER_LEAGUE}")
    for name in INTERVIEW_SCENARIOS:
        a = result["interview"][f"{name}_antes"]["totals"]
        d = result["interview"][f"{name}_depois"]["totals"]
        print(f"entrevista {name}: antes conf{a.get('confidence',0):+d} "
              f"pac{a.get('patience',0):+d} amb{a.get('ambition',0):+d} "
              f"orc{a.get('budgetWeeks',0):+d}sem tor{a.get('fans',0):+d} "
              f"mor{a.get('morale',0):+d} | depois conf{d.get('confidence',0):+d} "
              f"pac{d.get('patience',0):+d}")
    inv = result["inventory"]["world"]
    print(f"financeiro folha: {inv['finance_wage_objective_clubs']}/170 clubes, "
          f"razão p50={inv['wage_ratio_p10_p50_p90'][1]:.0f}‰, corte mediano "
          f"p/ 65%={inv['wage_cut_needed_to_650_median_max'][0]:.1%} "
          f"máx={inv['wage_cut_needed_to_650_median_max'][1]:.1%}")
    for key, sim in result["simulation"].items():
        print(f"{key}: demissão {sim['dismissed_share']:.2%} aviso "
              f"{sim['ever_warning_share']:.1%} conf média "
              f"{sim['confidence_mean']:.1f} pac média {sim['patience_mean']:.1f} "
              f"objetivos falhados {sim['objectives_failed_share']:.1%}")
        print("  " + " ".join(
            f"{kind}:sup{v['exceeded']:.0%}/cum{v['met']:.0%}/fal{v['failed']:.0%}"
            for kind, v in sim["objectives"].items()))


if __name__ == "__main__":
    main()
