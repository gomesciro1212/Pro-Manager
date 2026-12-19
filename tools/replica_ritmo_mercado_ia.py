#!/usr/bin/env python3
"""Réplica do ritmo do mercado da IA (MarketEngine.runAiMarket/aiDealFor +
respostas da CPU + decisão do jogador + validação/execução) sobre a base v1.

Mundo: 170 clubes, 4.456 jogadores, papel inicial pela hierarquia de
overall, moral 50, ninguém listado/emprestado, orçamento de transferência
e teto de folha do pacote, caixa inicial do pacote, margem descontando a
folha de jogadores e a comissão inicial estimada pelas fórmulas do
StaffEngine (qualidade média da reputação, sem jitter). Saúde financeira
pela fórmula do FinanceEngine (caixa contra 8 semanas de queima líquida;
academia fora da queima, custo pequeno declarado). Caixa não anda com
receita/despesa semanal nem prêmio: só taxas/bônus executados mexem —
declarado, tende a subestimar saúde no fim da temporada.

Calendário replicado: 1º/jul/2026 a 30/jun/2027, dia a dia, na ordem do
processDay (expira, retry de aceita, respostas da CPU, IA abre). Janelas:
verão 1º/jul–1º/set, janeiro 1–31; fora de janela a IA só abre agente
livre com 30% de chance de 1 abertura/dia. seasonYear=2027 (temporada
2026/27) o ano inteiro, como na progressão. Usuário fora do mundo (todos
os 170 são CPU; no jogo são 169 + usuário, diferença declarada).

Não replicado: scout interessado abrindo negociação (máx. 8/semana),
renovações, retorno de empréstimo, listagens, desempenho/moral evoluindo,
fornada/aposentadoria. Prova final é o harness no CI contra os portões
(summer/january movements e fees por clube).

Variantes: "antes" = desenho encontrado; "depois" = recalibração do
ritmo; "livre" = depois + agente livre considerado na janela. Saída em
tools/replica-ritmo-mercado-ia-resultado.json.
"""
import bisect
import collections
import copy
import datetime
import json
import math
import random
import statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = json.loads((ROOT / "dados/pacote-v1.json").read_text())
SEASONS = 12
SEED = 20261217
SEASON_YEAR = 2027
FREE_WINDOW_BONUS = 14.0

LINE = {"GK": "GK", "RB": "DEF", "LB": "DEF", "RWB": "DEF", "LWB": "DEF",
        "CB": "DEF", "DM": "MID", "CM": "MID", "RM": "MID", "LM": "MID",
        "AM": "MID", "RW": "ATT", "LW": "ATT", "CF": "ATT", "ST": "ATT"}
POS_FACTOR = {"GK": 0.75, "RB": 0.92, "LB": 0.92, "RWB": 0.92, "LWB": 0.92,
              "CB": 0.95, "DM": 0.98, "CM": 1.00, "RM": 1.02, "LM": 1.02,
              "AM": 1.05, "RW": 1.08, "LW": 1.08, "CF": 1.12, "ST": 1.15}
ROLE_ORD = {"KEY": 0, "FIRST": 1, "ROT": 2, "BACKUP": 3, "YOUTH": 4}
ASK_FACTOR = {"KEY": 1.30, "FIRST": 1.12, "ROT": 1.05, "BACKUP": 0.95,
              "YOUTH": 0.95}  # KEY saudável 1.25+0.05; saúde ajusta abaixo


def age_factor(a):
    return (0.80 if a <= 18 else 0.88 if a == 19 else 0.95 if a == 20
            else 1.02 if a == 21 else 1.08 if a <= 23 else 1.12 if a <= 28
            else 1.05 if a == 29 else 0.95 if a == 30 else 0.82 if a == 31
            else 0.68 if a == 32 else 0.55 if a == 33 else 0.43 if a == 34
            else 0.34 if a == 35 else 0.27 if a == 36 else 0.21 if a == 37
            else 0.16)


def round_money(v):
    step = 50_000 if v >= 10_000_000 else 10_000
    return math.floor(v / step + 0.5) * step


def staff_weekly_wage(rep):
    """Comissão inicial média (StaffEngine, sem jitter/especialidade)."""
    ceiling = min(95, 30 + rep * 70 // 100)
    total = 0
    for base_q, wage60 in ((32 + rep * 55 // 100, 4500),
                           (30 + rep * 50 // 100, 2600),
                           (30 + rep * 55 // 100, 3000),
                           (28 + rep * 55 // 100, 1900),
                           (30 + rep * 55 // 100, 3000)):
        q = max(20, min(ceiling, base_q))
        total += max(250, round(wage60 * q * q / 3600 / 50) * 50)
    scout_level = 4 if rep >= 85 else 3 if rep >= 70 else 2 if rep >= 55 else 1
    scout_count = 4 if rep >= 85 else 3 if rep >= 70 else 2 if rep >= 55 else 1
    level_wage = [600, 1200, 2200, 3600, 5500]
    for i in range(scout_count):
        lvl = scout_level if i == 0 else max(1, scout_level - 1)
        total += level_wage[lvl - 1] * 1.1  # região WORLD; especialidade média fora
    return total


class World:
    def __init__(self, variant):
        self.variant = variant
        self.clubs = {}
        self.players = {}
        by_club = collections.defaultdict(list)
        for p in PKG["players"]:
            if p["clubId"]:
                by_club[p["clubId"]].append(p)
        role = {}
        for cid, squad in by_club.items():
            for i, p in enumerate(sorted(squad, key=lambda x: -x["overall"]), 1):
                role[p["id"]] = ("KEY" if i <= 3 else "FIRST" if i <= 14
                                 else "ROT" if i <= 20
                                 else "YOUTH" if p["age"] <= 18 else "BACKUP")
        for p in PKG["players"]:
            self.players[p["id"]] = {
                "id": p["id"], "club": p["clubId"], "age": p["age"],
                "pos": p["primaryPosition"], "secondary": p["secondaryPositions"],
                "ovr": p["overall"], "pot": p["potential"],
                "value_src": p["marketValueEur"], "wage": p["weeklyWageEur"],
                "contract_until": p["contractUntilSeasonYear"],
                "role": role.get(p["id"], "BACKUP"), "morale": 50,
                "loan_parent": None, "loan_share": 100, "attrs": p["attributes"],
                "attr_fit": None,
                "release_clause": None,
            }
        league_of = {cid: l["id"] for l in PKG["leagues"] for cid in l["clubIds"]}
        for c in PKG["clubs"]:
            self.clubs[c["id"]] = {
                "id": c["id"], "league": league_of[c["id"]],
                "rep": c["reputation"], "budget": c["transferBudgetEur"],
                "spend": 0, "income": 0, "wage_cap": c["weeklyWageBudgetEur"],
                "cash": c["initialCashEur"], "sponsor": c["sponsorWeeklyIncomeEur"],
                "operating": c["operatingCostWeeklyEur"],
                "staff_wage": staff_weekly_wage(c["reputation"]),
            }
        self.negotiations = []
        self.next_id = 1
        self.stats = collections.Counter()
        self.moves = []          # (janela, tipo, taxa, comprador, vendedor, jogador)
        self.moved_day = {}
        self.current_day = 0
        self.openings_by_day = collections.Counter()
        self.need_hits = collections.Counter()
        self._squad_cache = {}
        self._bill_cache = {}
        self._size_cache = {}
        self._level_cache = {}
        # escassez por posição (overall não muda na réplica)
        self.pos_overalls = collections.defaultdict(list)
        for p in self.players.values():
            self.pos_overalls[p["pos"]].append(p["ovr"])
        for v in self.pos_overalls.values():
            v.sort()
        self.by_overall = sorted(self.players.values(), key=lambda p: p["ovr"])
        self.overall_keys = [p["ovr"] for p in self.by_overall]

    # ---------- leituras de estado ----------
    def squad(self, cid):
        if cid not in self._squad_cache:
            self._squad_cache[cid] = [p for p in self.players.values()
                                      if p["club"] == cid]
        return self._squad_cache[cid]

    def invalidate(self, *cids):
        for cid in cids:
            if cid:
                self._squad_cache.pop(cid, None)
                self._bill_cache.pop(cid, None)
                self._size_cache.pop(cid, None)
                self._level_cache.pop(cid, None)

    def prof_size(self, cid):
        if cid not in self._size_cache:
            self._size_cache[cid] = sum(
                1 for p in self.squad(cid) if p["role"] != "YOUTH")
        return self._size_cache[cid]

    def wage_bill(self, cid):
        if cid not in self._bill_cache:
            total = 0
            for p in self.squad(cid):
                total += (p["wage"] * p["loan_share"] // 100
                          if p["loan_parent"] else p["wage"])
            for p in self.players.values():
                if p["loan_parent"] == cid and p["club"] != cid:
                    total += p["wage"] * (100 - p["loan_share"]) // 100
            self._bill_cache[cid] = total
        return self._bill_cache[cid]

    def margin(self, cid):
        c = self.clubs[cid]
        return c["wage_cap"] - self.wage_bill(cid) - c["staff_wage"]

    def reserved(self, cid):
        total = 0
        for n in self.negotiations:
            if n["status"] in ("OPEN", "COUNTERED", "ACCEPTED") and n["buyer"] == cid:
                buyer_terms = n["last_buyer_terms"]
                total += (buyer_terms["fee"] + buyer_terms["bonus"]
                          if n["kind"] in ("TRANSFER", "LOAN") else buyer_terms["bonus"])
        return total

    def available_budget(self, cid):
        c = self.clubs[cid]
        return c["budget"] - c["spend"] + c["income"] - self.reserved(cid)

    def health(self, cid):
        c = self.clubs[cid]
        burn = max(0, self.wage_bill(cid) + c["staff_wage"] + c["operating"]
                   - c["sponsor"])
        ref = max(burn * 8, 500_000)
        cash = c["cash"]
        if cash >= ref:
            return "HEALTHY"
        if cash >= ref / 2:
            return "WATCH"
        if cash >= 0:
            return "RESTRICTED"
        if cash >= -ref / 2:
            return "CRISIS"
        return "ADMINISTRATION"

    def club_level(self, cid):
        if cid not in self._level_cache:
            squad = [p for p in self.squad(cid) if p["role"] != "YOUTH"]
            top = sorted((p["ovr"] for p in squad), reverse=True)[:18]
            self._level_cache[cid] = sum(top) / len(top) if top else 65.0
        return self._level_cache[cid]

    def best_xi(self, cid):
        squad = sorted((p["ovr"] for p in self.squad(cid)), reverse=True)[:11]
        return sum(squad) / len(squad) if squad else 0.0

    # ---------- avaliação (PlayerValuation) ----------
    def asking(self, p, buyer):
        curve = 250_000 * math.exp((p["ovr"] - 55) * 0.16)
        v = math.sqrt(curve * p["value_src"]) if p["value_src"] > 0 else curve
        up = max(0, p["pot"] - p["ovr"])
        if up > 0 and p["age"] <= 27:
            w = 1.0 if p["age"] <= 21 else 0.7 if p["age"] <= 24 else 0.4
            v *= 1 + min(0.30, up * 0.02) * w
        v *= age_factor(p["age"])
        if p["club"]:
            yl = p["contract_until"] - SEASON_YEAR
            v *= (1.05 if yl >= 4 else 1.00 if yl == 3 else 0.88 if yl == 2
                  else 0.65 if yl == 1 else 0.35 if yl == 0 else 0.15)
        v *= POS_FACTOR[p["pos"]]
        lst = self.pos_overalls[p["pos"]]
        comp = len(lst) - bisect.bisect_left(lst, p["ovr"] - 2) - 1
        v *= (1.18 if comp <= 5 else 1.10 if comp <= 15 else 1.04 if comp <= 30
              else 1.00 if comp <= 60 else 0.94)
        if buyer and buyer != p["club"]:
            squad = self.squad(buyer)
            at = [q for q in squad if q["pos"] == p["pos"]]
            need = (1.15 if len(at) <= 1 else 1.07 if len(at) == 2
                    else 0.95 if len(at) >= 4 else 1.00)
            if at:
                best = max(q["ovr"] for q in at)
                if p["ovr"] >= best + 3:
                    need += 0.10
                elif p["ovr"] <= best - 5:
                    need -= 0.08
            v *= min(1.30, max(0.85, need))
            lvl = self.club_level(buyer)
            v *= (1.12 if lvl >= 82 else 1.06 if lvl >= 78 else 1.00 if lvl >= 74
                  else 0.95 if lvl >= 70 else 0.90)
        seller = p["loan_parent"] or p["club"]
        ask_factor = 1.0
        if seller:
            health = self.health(seller)
            v *= {"HEALTHY": 1.0, "WATCH": 0.98, "RESTRICTED": 0.93,
                  "CRISIS": 0.85, "ADMINISTRATION": 0.78}[health]
            ask_factor = ASK_FACTOR[p["role"]]
            if p["role"] == "KEY" and health != "HEALTHY":
                ask_factor = 1.25
        if v > 60_000_000:
            v = 60_000_000 + (v - 60_000_000) * 0.55
        value = max(25_000, round_money(v))
        if not p["club"]:
            return 0
        return max(25_000, round_money(value * ask_factor))

    # ---------- validação/execução ----------
    def validate(self, kind, p, buyer, seller, terms, window, exclude_reserved=0):
        owner = p["loan_parent"] or p["club"]
        if kind == "TRANSFER" and (owner is None or seller != owner or buyer == owner):
            return "dono"
        if kind == "LOAN" and (owner is None or seller != owner or buyer == owner
                               or p["loan_parent"]):
            return "dono"
        if kind == "FREE" and p["club"] is not None:
            return "dono"
        if kind in ("TRANSFER", "LOAN") and window is None:
            return "janela"
        if p["role"] != "YOUTH" and p["club"] != buyer:
            if self.prof_size(buyer) + 1 > 28:
                return "elenco_max"
        if seller and seller != buyer and p["club"] == seller and p["role"] != "YOUTH":
            if self.prof_size(seller) - 1 < 18:
                return "elenco_min"
        budget_amount = (terms["fee"] + terms["bonus"] if kind in ("TRANSFER", "LOAN")
                         else terms["bonus"])
        if budget_amount > self.available_budget(buyer) + exclude_reserved:
            return "orcamento"
        if kind == "LOAN":
            wage_delta = p["wage"] * terms["share"] // 100
        else:
            wage_delta = terms["wage"]
        if wage_delta > self.margin(buyer):
            return "margem"
        health = self.health(buyer)
        if budget_amount > 0 and health not in ("HEALTHY", "WATCH"):
            return "saude_taxa"
        if wage_delta > 0 and health in ("CRISIS", "ADMINISTRATION"):
            return "saude_folha"
        return None

    def projected_role(self, buyer, p):
        rank = sum(1 for q in self.squad(buyer)
                   if q["role"] != "YOUTH" and q["id"] != p["id"]
                   and q["ovr"] > p["ovr"])
        return ("KEY" if rank <= 2 else "FIRST" if rank <= 10
                else "ROT" if rank <= 17 else "YOUTH" if p["age"] <= 21
                else "BACKUP")

    def player_accepts(self, kind, p, buyer, seller, terms):
        if kind == "LOAN":
            score = {"KEY": -3, "FIRST": -1, "ROT": 1, "BACKUP": 2,
                     "YOUTH": 2}[p["role"]]
            if p["age"] <= 21:
                score += 1
            bl, sl = self.club_level(buyer), self.club_level(seller)
            if bl < sl - 3:
                score += 2
            if bl > sl + 3:
                score -= 1
            return score >= 0
        ratio = terms["wage"] / p["wage"] if p["wage"] > 0 else 2.0
        score = (6 if ratio >= 2.25 else 5 if ratio >= 1.75 else 4 if ratio >= 1.40
                 else 3 if ratio >= 1.25 else 2 if ratio >= 1.10 else 1 if ratio >= 1.00
                 else 0 if ratio >= 0.90 else -2 if ratio >= 0.80 else -4)
        role_delta = ROLE_ORD[p["role"]] - ROLE_ORD[self.projected_role(buyer, p)]
        score += 2 if role_delta > 0 else 1 if role_delta == 0 else -1 if role_delta == -1 else -3
        rep_delta = self.clubs[buyer]["rep"] - (self.clubs[seller]["rep"] if seller else 40)
        score += (2 if rep_delta >= 15 else 1 if rep_delta >= 5
                  else -2 if rep_delta <= -15 else -1 if rep_delta <= -5 else 0)
        if kind == "FREE":
            score += 1
        if terms["years"] >= 4 and (p["age"] >= 30 or ratio >= 1.0):
            score += 1
        if terms["years"] == 1 and p["age"] <= 27:
            score -= 1
        return score >= 1

    def execute(self, n, window):
        p = self.players[n["player"]]
        buyer, seller, terms = n["buyer"], n["seller"], n["terms"]
        old_club = p["club"]
        if n["kind"] in ("TRANSFER", "LOAN"):
            self.clubs[buyer]["spend"] += terms["fee"] + terms["bonus"]
            self.clubs[seller]["income"] += terms["fee"]
            self.clubs[buyer]["cash"] -= terms["fee"] + terms["bonus"]
            self.clubs[seller]["cash"] += terms["fee"]
        else:
            self.clubs[buyer]["spend"] += terms["bonus"]
            self.clubs[buyer]["cash"] -= terms["bonus"]
        if n["kind"] == "LOAN":
            p["loan_parent"] = seller
            p["loan_share"] = terms["share"]
            p["club"] = buyer
            p["role"] = self.projected_role(buyer, p)
        else:
            p["club"] = buyer
            p["loan_parent"] = None
            p["loan_share"] = 100
            p["wage"] = terms["wage"]
            p["contract_until"] = SEASON_YEAR + terms["years"] - 1
            p["release_clause"] = terms.get("clause")
            p["role"] = self.projected_role(buyer, p)
        p["morale"] = min(100, p["morale"] + 5)
        self.invalidate(old_club, buyer, seller)
        n["status"] = "COMPLETED"
        self.stats[f"executed_{n['kind']}"] += 1
        self.moves.append((window or "FORA", n["kind"], terms["fee"], buyer,
                           seller, p["id"]))
        self.moved_day[p["id"]] = self.current_day
        for other in self.negotiations:
            if (other is not n and other["player"] == p["id"]
                    and other["status"] in ("OPEN", "COUNTERED", "ACCEPTED")):
                other["status"] = "EXPIRED"
                self.stats["closed_player_moved"] += 1

    def try_accept(self, n, window):
        """acceptInternal: decisão do jogador, depois execução validada."""
        p = self.players[n["player"]]
        if not self.player_accepts(n["kind"], p, n["buyer"], n["seller"], n["terms"]):
            n["status"] = "REJECTED"
            self.stats["rejected_by_player"] += 1
            return
        reserved = (n["last_buyer_terms"]["fee"] + n["last_buyer_terms"]["bonus"]
                    if n["kind"] in ("TRANSFER", "LOAN")
                    else n["last_buyer_terms"]["bonus"])
        invalid = self.validate(n["kind"], p, n["buyer"], n["seller"],
                                n["terms"], window, exclude_reserved=reserved)
        if invalid:
            n["status"] = "ACCEPTED"
            n["failure"] = invalid
            self.stats[f"accepted_pending_{invalid}"] += 1
        else:
            self.execute(n, window)

    # ---------- respostas da CPU ----------
    def seller_response(self, n, day, window):
        p = self.players[n["player"]]
        terms = n["terms"]
        asking = self.asking(p, n["buyer"])
        if n["kind"] == "LOAN":
            if p["role"] == "KEY":
                n["status"] = "REJECTED"
                self.stats["rejected_seller_loan_key"] += 1
            elif terms["share"] >= 50 and p["role"] != "FIRST":
                self.try_accept(n, window)
            else:
                terms = dict(terms)
                terms["share"] = 100 if p["role"] == "FIRST" else 70
                n["terms"] = terms
                n["status"] = "COUNTERED"
                n["last_offer"] = n["seller"]
                n["expires"] = max(n["expires"], day + (7 if window == "JANUARY" else 14))
                self.stats["counter_seller"] += 1
            return
        years_left = p["contract_until"] - SEASON_YEAR
        motivated = (p["role"] in ("BACKUP", "YOUTH") or years_left <= 1
                     or self.health(n["seller"]) not in ("HEALTHY", "WATCH"))
        accept_t = asking * (85 if motivated else 98) // 100
        reject_t = asking * (40 if motivated else 55) // 100
        if terms["fee"] >= accept_t:
            self.try_accept(n, window)
        elif terms["fee"] < reject_t:
            n["status"] = "REJECTED"
            self.stats["rejected_seller_price"] += 1
        else:
            counter_fee = round_money((terms["fee"] + asking) / 2)
            counter_fee = max(counter_fee, round_money(terms["fee"] * 1.03))
            n["terms"] = dict(terms, fee=counter_fee)
            n["status"] = "COUNTERED"
            n["last_offer"] = n["seller"]
            n["expires"] = max(n["expires"], day + (7 if window == "JANUARY" else 14))
            self.stats["counter_seller"] += 1

    def buyer_response(self, n, day, window):
        p = self.players[n["player"]]
        terms = n["terms"]
        asking = self.asking(p, n["buyer"])
        if n["kind"] == "LOAN":
            reserved = n["last_buyer_terms"]["fee"] + n["last_buyer_terms"]["bonus"]
            invalid = self.validate("LOAN", p, n["buyer"], n["seller"], terms,
                                    window, exclude_reserved=reserved)
            if invalid is None and terms["fee"] <= asking * 10 // 100:
                self.try_accept(n, window)
            else:
                n["status"] = "WITHDRAWN"
                self.stats["withdrawn_buyer_loan"] += 1
            return
        buyer_offers = n["buyer_offers"]
        if terms["fee"] <= asking * 108 // 100:
            reserved = n["last_buyer_terms"]["fee"] + n["last_buyer_terms"]["bonus"]
            invalid = self.validate("TRANSFER", p, n["buyer"], n["seller"],
                                    terms, window, exclude_reserved=reserved)
            if invalid is None:
                self.try_accept(n, window)
            else:
                n["status"] = "WITHDRAWN"
                self.stats[f"withdrawn_buyer_{invalid}"] += 1
        elif terms["fee"] <= asking * 130 // 100 and buyer_offers < 3:
            counter_fee = round_money((n["last_buyer_terms"]["fee"] + terms["fee"]) / 2)
            counter = dict(terms, fee=counter_fee)
            reserved = n["last_buyer_terms"]["fee"] + n["last_buyer_terms"]["bonus"]
            invalid = self.validate("TRANSFER", p, n["buyer"], n["seller"],
                                    counter, window, exclude_reserved=reserved)
            if invalid:
                n["status"] = "WITHDRAWN"
                self.stats[f"withdrawn_buyer_{invalid}"] += 1
            else:
                n["terms"] = counter
                n["last_buyer_terms"] = counter
                n["buyer_offers"] += 1
                n["status"] = "COUNTERED"
                n["last_offer"] = n["buyer"]
                n["expires"] = max(n["expires"], day + (7 if window == "JANUARY" else 14))
                self.stats["counter_buyer"] += 1
        else:
            n["status"] = "WITHDRAWN"
            self.stats["withdrawn_buyer_price"] += 1

    # ---------- IA ----------
    def attribute_fit(self, p):
        if p["attr_fit"] is not None:
            return p["attr_fit"]
        a = p["attrs"]
        line = LINE[p["pos"]]
        if line == "GK":
            gk = a.get("goalkeeper") or {}
            vals = [gk.get(k) for k in ("reflexes", "handling", "oneOnOne")]
            vals = [v for v in vals if v is not None]
        elif line == "DEF":
            vals = [a["technical"]["tackling"], a["mental"]["positioning"],
                    a["physical"]["strength"], a["technical"]["heading"]]
        elif line == "MID":
            vals = [a["technical"]["passing"], a["mental"]["vision"],
                    a["mental"]["workRate"], a["technical"]["technique"]]
        else:
            vals = [a["technical"]["finishing"], a["physical"]["pace"],
                    a["technical"]["dribbling"], a["mental"]["composure"]]
        p["attr_fit"] = sum(vals) // len(vals) if vals else p["ovr"]
        return p["attr_fit"]

    def ai_deal(self, buyer, window, rng, day=0):
        squad = [p for p in self.squad(buyer) if p["role"] != "YOUTH"]
        if not squad:
            return None
        level = self.club_level(buyer)
        margin = self.margin(buyer)
        budget = self.available_budget(buyer)
        targets = {"GK": 2, "DEF": 8, "MID": 8, "ATT": 5}
        depth = {l: sum(1 for p in squad if LINE[p["pos"]] == l) for l in targets}
        best = {l: max([p["ovr"] for p in squad if LINE[p["pos"]] == l], default=0)
                for l in targets}
        weakest = max(targets, key=lambda l: (targets[l] - depth[l]) * 3.0
                      + (level - best[l]) / 4.0)
        active = [n for n in self.negotiations
                  if n["status"] in ("OPEN", "COUNTERED", "ACCEPTED")]
        active_by_seller = collections.Counter(n["seller"] for n in active)
        active_for_buyer = {n["player"] for n in active if n["buyer"] == buyer}
        lo = bisect.bisect_left(self.overall_keys, math.ceil(level - 4))
        hi = bisect.bisect_right(self.overall_keys, math.floor(level + 9))
        candidates = []
        for p in self.by_overall[lo:hi]:
            if p["club"] == buyer or p["age"] > 33:
                continue
            if p["id"] in active_for_buyer:
                continue
            if (self.variant in ("depois", "livre") and p["id"] in self.moved_day
                    and day - self.moved_day[p["id"]] < 180):
                continue
            free = p["club"] is None
            if window is None and not free:
                continue
            owner = p["loan_parent"] or p["club"]
            if not free:
                if owner is None or owner == buyer:
                    continue
                if p["club"] == owner and self.prof_size(owner) <= 18:
                    continue
                if active_by_seller.get(owner, 0) >= 4:
                    continue
            offered = max(int(p["wage"] * 1.12), p["wage"] + 5000)
            loan_candidate = (not free and p["age"] <= 22
                              and p["role"] in ("BACKUP", "YOUTH")
                              and not p["loan_parent"])
            if not loan_candidate and offered > margin:
                continue
            utility = 0.0
            if LINE[p["pos"]] == weakest:
                utility += 30.0
            if any(LINE[s] == weakest for s in p["secondary"]):
                utility += 12.0
            upgrade = p["ovr"] - best[LINE[p["pos"]]]
            utility += max(-5, min(10, upgrade)) * 4.0
            utility += (10.0 if 23 <= p["age"] <= 28 else 6.0 if p["age"] <= 22
                        else -8.0 if p["age"] >= 31 else 0.0)
            if not free and p["contract_until"] - SEASON_YEAR <= 1:
                utility += 8.0
            utility += max(-10, min(10, self.attribute_fit(p) - p["ovr"]))
            if self.variant in ("depois", "livre") and loan_candidate:
                utility += 20.0
            if self.variant == "livre" and free and window is not None:
                # Taxa zero/imediato: sem isto a utilidade ignora o custo
                # evitado e o agente livre nunca vence contratado na janela.
                utility += FREE_WINDOW_BONUS
                if depth[weakest] < targets[weakest]:
                    utility += 8.0
            utility += rng.random() * 8.0
            candidates.append((utility, p))
        if not candidates:
            return None
        candidates.sort(key=lambda t: (-t[0], t[1]["id"]))
        for _, p in candidates[:8]:
            asking = self.asking(p, buyer)
            offered = max(int(p["wage"] * 1.12), p["wage"] + 5000)
            years = 4 if p["age"] <= 27 else 3 if p["age"] <= 30 else 2
            if p["club"] is None:
                if offered > margin:
                    continue
                bonus = min(offered * 4, max(0, budget))
                return ("FREE", p, {"fee": 0, "bonus": bonus, "wage": offered,
                                    "years": years, "share": 100}, weakest)
            if (p["age"] <= 22 and p["role"] in ("BACKUP", "YOUTH")
                    and not p["loan_parent"]
                    and rng.random() < (0.60 if self.variant in ("depois", "livre") else 0.35)):
                share = 100 if rng.random() < 0.5 else 80
                if p["wage"] * share // 100 > margin:
                    continue
                fee = round_money(asking * 0.03)
                if fee > budget:
                    continue
                return ("LOAN", p, {"fee": fee, "bonus": 0, "wage": 0,
                                    "years": years, "share": share}, weakest)
            if offered > margin:
                continue
            factor = (0.88 + rng.random() * 0.10 if self.variant in ("depois", "livre")
                      else 0.95 + rng.random() * 0.08)
            fee = round_money(asking * factor)
            if fee > budget:
                continue
            return ("TRANSFER", p, {"fee": fee, "bonus": 0, "wage": offered,
                                    "years": years, "share": 100,
                                    "clause": fee * 3 if rng.random() < 0.4 else None},
                    weakest)
        return None

    def run_ai_day(self, day, date, window, rng):
        if window == "SUMMER" and ((date.month == 8 and date.day >= 29)
                                   or (date.month == 9 and date.day == 1)):
            target = 7 + rng.randrange(4)
        elif window == "SUMMER":
            target = 3 + rng.randrange(3)
        elif window == "JANUARY" and date.day >= 29:
            target = 3 + rng.randrange(2)
        elif window == "JANUARY":
            target = 1 + rng.randrange(2)
        else:
            target = 1 if rng.random() < 0.30 else 0
        self.stats[f"target_{window or 'FORA'}"] += target
        opened = attempts = 0
        used = set()
        while opened < target and attempts < target * 15:
            attempts += 1
            active_by_buyer = collections.Counter(
                n["buyer"] for n in self.negotiations
                if n["status"] in ("OPEN", "COUNTERED", "ACCEPTED"))
            eligible = [cid for cid in sorted(self.clubs)
                        if cid not in used and self.prof_size(cid) < 28
                        and self.margin(cid) > 0
                        and active_by_buyer.get(cid, 0) < 3
                        and (self.health(cid) in ("HEALTHY", "WATCH")
                             or window is None)]
            if not eligible:
                break
            buyer = rng.choice(eligible)
            deal = self.ai_deal(buyer, window, rng, day)
            if deal is None:
                self.stats["attempt_no_deal"] += 1
                continue
            kind, p, terms, weakest = deal
            seller = None if kind == "FREE" else (p["loan_parent"] or p["club"])
            invalid = self.validate(kind, p, buyer, seller, terms, window)
            if invalid:
                self.stats[f"open_invalid_{invalid}"] += 1
                continue
            n = {"id": self.next_id, "kind": kind, "player": p["id"],
                 "buyer": buyer, "seller": seller, "terms": terms,
                 "last_buyer_terms": terms, "buyer_offers": 1,
                 "status": "OPEN", "last_offer": buyer,
                 "expires": day + (7 if window == "JANUARY" else 14),
                 "opened_window": window or "FORA", "weakest": weakest}
            self.next_id += 1
            self.negotiations.append(n)
            opened += 1
            used.add(buyer)
            self.stats[f"opened_{window or 'FORA'}_{kind}"] += 1
            self.openings_by_day[window or "FORA"] += 1
            self.need_hits["weakest_line" if LINE[p["pos"]] == weakest
                           else "other_line"] += 1
            if kind == "FREE":
                self.try_accept(n, window)
            elif (kind == "TRANSFER" and p["release_clause"]
                  and terms["fee"] >= p["release_clause"]):
                self.try_accept(n, window)
            else:
                self.seller_response(n, day, window)
        self.stats[f"opened_total_{window or 'FORA'}"] += opened
        if opened < target:
            self.stats[f"target_short_{window or 'FORA'}"] += target - opened

    def process_day(self, day, date, rng):
        self.current_day = day
        window = ("SUMMER" if date.month in (7, 8) or (date.month == 9 and date.day == 1)
                  else "JANUARY" if date.month == 1 else None)
        for n in sorted(self.negotiations, key=lambda x: x["id"]):
            if n["status"] in ("OPEN", "COUNTERED", "ACCEPTED") and n["expires"] < day:
                n["status"] = "EXPIRED"
                self.stats["expired"] += 1
        for n in sorted(self.negotiations, key=lambda x: x["id"]):
            if n["status"] == "ACCEPTED":
                self.try_accept(n, window)
        for n in sorted(self.negotiations, key=lambda x: x["id"]):
            if n["status"] not in ("OPEN", "COUNTERED"):
                continue
            if n["last_offer"] == n["buyer"] and n["seller"]:
                self.seller_response(n, day, window)
            elif n["last_offer"] == n["seller"]:
                self.buyer_response(n, day, window)
        self.run_ai_day(day, date, window, rng)


def simulate(variant, seed):
    rng = random.Random(seed)
    w = World(variant)
    initial = {cid: {"size": w.prof_size(cid), "xi": w.best_xi(cid),
                     "margin": w.margin(cid), "budget": w.clubs[cid]["budget"],
                     "health": w.health(cid)}
               for cid in w.clubs}
    start = datetime.date(2026, 7, 1)
    for day in range(365):
        w.process_day(day, start + datetime.timedelta(days=day), rng)
    return w, initial


def q(vals, ps=(10, 50, 90)):
    vals = sorted(vals)
    if not vals:
        return [None] * len(ps)
    return [vals[min(len(vals) - 1, int(len(vals) * p / 100))] for p in ps]


def summarize(variant):
    agg = collections.Counter()
    per_season = []
    club_rows = []
    for s in range(SEASONS):
        w, initial = simulate(variant, SEED + s)
        agg.update(w.stats)
        by_window = {}
        for window in ("SUMMER", "JANUARY", "FORA"):
            moves = [m for m in w.moves if m[0] == window]
            by_window[window] = {
                "moves": len(moves),
                "moves_per_club": len(moves) / 170,
                "fees_m": sum(m[2] for m in moves) / 1e6,
                "fees_per_club_m": sum(m[2] for m in moves) / 1e6 / 170,
                "kinds": dict(collections.Counter(m[1] for m in moves)),
            }
        sizes = [w.prof_size(cid) for cid in w.clubs]
        xis = sorted(((w.best_xi(cid), cid) for cid in w.clubs), reverse=True)
        total_xi = sum(x for x, _ in xis)
        top5 = sum(x for x, _ in xis[:5]) / total_xi * 100
        free_agents = sum(1 for p in w.players.values() if p["club"] is None)
        per_season.append({
            "windows": by_window, "sizes_min": min(sizes), "sizes_max": max(sizes),
            "sizes_mean": statistics.mean(sizes),
            "clubs_at_28": sum(1 for x in sizes if x >= 28),
            "clubs_at_18": sum(1 for x in sizes if x <= 18),
            "top5_share": top5, "xi_gap": xis[0][0] - xis[-1][0],
            "free_agents": free_agents,
            "need": dict(w.need_hits),
            "active_left": sum(1 for n in w.negotiations
                               if n["status"] in ("OPEN", "COUNTERED", "ACCEPTED")),
        })
        fees = [m[2] / 1e6 for m in w.moves if m[1] == "TRANSFER"]
        per_season[-1]["fee_m_p50_p90"] = q(fees, (50, 90))
        bought_players = [w.players[m[5]] for m in w.moves]
        per_season[-1]["bought_ovr_mean"] = statistics.mean(
            p["ovr"] for p in bought_players)
        per_season[-1]["bought_age_mean"] = statistics.mean(
            p["age"] for p in bought_players)
        move_counts = collections.Counter(m[5] for m in w.moves)
        per_season[-1]["repeat_moves"] = sum(
            c - 1 for c in move_counts.values() if c > 1)
        per_season[-1]["players_moved_twice_plus"] = sum(
            1 for c in move_counts.values() if c >= 2)
        bought = collections.Counter(m[3] for m in w.moves)
        sold = collections.Counter(m[4] for m in w.moves if m[4])
        spent = collections.Counter()
        earned = collections.Counter()
        for m in w.moves:
            spent[m[3]] += m[2]
            if m[4]:
                earned[m[4]] += m[2]
        for cid in w.clubs:
            club_rows.append({
                "league": w.clubs[cid]["league"], "bought": bought.get(cid, 0),
                "sold": sold.get(cid, 0), "spent_m": spent.get(cid, 0) / 1e6,
                "earned_m": earned.get(cid, 0) / 1e6,
                "size_end": w.prof_size(cid), "size_start": initial[cid]["size"],
                "xi_delta": w.best_xi(cid) - initial[cid]["xi"],
                "margin_end_k": w.margin(cid) / 1000,
                "budget_left_m": w.available_budget(cid) / 1e6,
                "spend_over_budget": (spent.get(cid, 0)
                                      / max(1, initial[cid]["budget"])),
                "health_start": initial[cid]["health"],
            })
    def mean(path):
        vals = []
        for row in per_season:
            cur = row
            for key in path:
                cur = cur[key]
            vals.append(cur)
        return statistics.mean(vals)
    result = {
        "seasons": SEASONS,
        "windows_mean": {win: {k: mean(("windows", win, k))
                               for k in ("moves", "moves_per_club", "fees_m",
                                         "fees_per_club_m")}
                         for win in ("SUMMER", "JANUARY", "FORA")},
        "kinds_mean": {win: {kind: statistics.mean(
            [r["windows"][win]["kinds"].get(kind, 0) for r in per_season])
            for kind in ("TRANSFER", "LOAN", "FREE")}
            for win in ("SUMMER", "JANUARY", "FORA")},
        "sizes": {"min": min(r["sizes_min"] for r in per_season),
                  "max": max(r["sizes_max"] for r in per_season),
                  "mean": mean(("sizes_mean",)),
                  "clubs_at_28_mean": mean(("clubs_at_28",)),
                  "clubs_at_18_mean": mean(("clubs_at_18",))},
        "top5_share_mean": mean(("top5_share",)),
        "xi_gap_mean": mean(("xi_gap",)),
        "free_agents_end_mean": mean(("free_agents",)),
        "active_left_mean": mean(("active_left",)),
        "fee_m_p50_mean": mean(("fee_m_p50_p90", 0)),
        "fee_m_p90_mean": mean(("fee_m_p50_p90", 1)),
        "bought_ovr_mean": mean(("bought_ovr_mean",)),
        "bought_age_mean": mean(("bought_age_mean",)),
        "repeat_moves_mean": mean(("repeat_moves",)),
        "players_moved_twice_plus_mean": mean(("players_moved_twice_plus",)),
        "need_share_weakest": (sum(r["need"].get("weakest_line", 0) for r in per_season)
                               / max(1, sum(sum(r["need"].values()) for r in per_season))),
        "stats_per_season": {k: v / SEASONS for k, v in sorted(agg.items())},
        "club": {
            "bought_mean": statistics.mean(r["bought"] for r in club_rows),
            "bought_p90": q([r["bought"] for r in club_rows], (90,))[0],
            "bought_max": max(r["bought"] for r in club_rows),
            "sold_mean": statistics.mean(r["sold"] for r in club_rows),
            "zero_buys_share": statistics.mean(1 if r["bought"] == 0 else 0
                                               for r in club_rows),
            "spent_m_p50_p90_max": q([r["spent_m"] for r in club_rows], (50, 90, 100)),
            "xi_delta_p10_p50_p90": q([r["xi_delta"] for r in club_rows]),
            "margin_end_k_p10_p50_p90": q([r["margin_end_k"] for r in club_rows]),
            "budget_left_m_p10_p50_p90": q([r["budget_left_m"] for r in club_rows]),
            "health_start": dict(collections.Counter(r["health_start"]
                                                     for r in club_rows)),
            "spend_over_budget_p50_p90_max": q(
                [r["spend_over_budget"] for r in club_rows], (50, 90, 100)),
        },
        "by_league": {},
    }
    for league in sorted({r["league"] for r in club_rows}):
        rows = [r for r in club_rows if r["league"] == league]
        result["by_league"][league] = {
            "bought_mean": statistics.mean(r["bought"] for r in rows),
            "sold_mean": statistics.mean(r["sold"] for r in rows),
            "spent_m_mean": statistics.mean(r["spent_m"] for r in rows),
            "earned_m_mean": statistics.mean(r["earned_m"] for r in rows),
            "xi_delta_mean": statistics.mean(r["xi_delta"] for r in rows),
            "size_end_mean": statistics.mean(r["size_end"] for r in rows),
        }
    return result


def main():
    result = {variant: summarize(variant) for variant in ("antes", "depois", "livre")}
    out = ROOT / "tools/replica-ritmo-mercado-ia-resultado.json"
    out.write_text(json.dumps(result, ensure_ascii=False, indent=1))
    for variant, r in result.items():
        print(f"== {variant} ({SEASONS} temporadas) ==")
        for win in ("SUMMER", "JANUARY", "FORA"):
            w = r["windows_mean"][win]
            k = r["kinds_mean"][win]
            print(f"{win}: mov {w['moves']:.1f} ({w['moves_per_club']:.2f}/clube) "
                  f"taxas €{w['fees_m']:.1f}M (€{w['fees_per_club_m']:.2f}M/clube) "
                  f"T{k['TRANSFER']:.0f}/E{k['LOAN']:.0f}/L{k['FREE']:.0f}")
        print(f"elenco min{r['sizes']['min']} max{r['sizes']['max']} "
              f"média{r['sizes']['mean']:.1f} em28={r['sizes']['clubs_at_28_mean']:.1f} "
              f"em<=18={r['sizes']['clubs_at_18_mean']:.1f} | top5 {r['top5_share_mean']:.2f}% "
              f"gapXI {r['xi_gap_mean']:.1f} livres {r['free_agents_end_mean']:.0f} "
              f"ativas fim {r['active_left_mean']:.1f} necessidade {r['need_share_weakest']:.0%}")
        c = r["club"]
        print(f"clube: comprou média{c['bought_mean']:.2f} p90={c['bought_p90']} "
              f"max{c['bought_max']} zero={c['zero_buys_share']:.0%} vendeu{c['sold_mean']:.2f} "
              f"gasto p50/p90/max €{c['spent_m_p50_p90_max'][0]:.1f}/"
              f"{c['spent_m_p50_p90_max'][1]:.1f}/{c['spent_m_p50_p90_max'][2]:.1f}M "
              f"margem fim p50 €{c['margin_end_k_p50_p90' if False else 'margin_end_k_p10_p50_p90'][1]:.0f}k")
        print("stats/temporada:", {k: round(v, 1) for k, v in
                                   r["stats_per_season"].items()})


if __name__ == "__main__":
    main()
