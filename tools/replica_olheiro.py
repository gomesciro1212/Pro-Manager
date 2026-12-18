#!/usr/bin/env python3
"""Réplica analítica do olheiro (ScoutingEngine) sobre a base v1.

Reproduz fielmente, em aritmética inteira igual à do Kotlin:
- ganho diário por nível (16/24/34/46/60), especialidade (x1,5 casa,
  x1,25 tático, x1,0 geral, x0,8 errada) e região (x1,25 casa, x1,0
  mundial, x0,8 estranha), com retorno decrescente (1000-k)/1000;
- rotação de missão (capacidade 2+nível alvos/dia sobre até 12 alvos)
  e decaimento diário x992/1000 nos dias sem observação;
- faixa estimada: largura mínima potencial 2+22(1000-k)/1000 e atributo
  2+18(1000-k)/1000, extra determinístico 0..3, centro = prior público
  misturado com a verdade por k/1000 + viés determinístico ±8(1000-k),
  hash estável FNV-1a+SplitMix idêntico ao do núcleo. O prior de atributo
  é regressão por grupo de posição sobre o overall exato (75% primária,
  25% média das secundárias públicas), calibrada nesta réplica;
- salário semanal por nível/especialidade/região.

Overall é exato e não entra na réplica. Clube observador: middlesbrough
(o viés depende do par clube/jogador; agregado sobre 4.4k jogadores).
"""
import json, math, statistics
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LEVEL_GAIN = [16, 24, 34, 46, 60]
LEVEL_WAGE = [600, 1200, 2200, 3600, 5500]
MASK = (1 << 64) - 1

def trunc_div(a, b):
    q = abs(a) // abs(b)
    return q if (a < 0) == (b < 0) else -q

def stable_hash(text):
    h = 0xcbf29ce484222325
    for byte in text.encode():
        h = ((h ^ byte) * 0x100000001b3) & MASK
    h ^= h >> 33; h = (h * 0xff51afd7ed558ccd) & MASK
    h ^= h >> 33; h = (h * 0xc4ceb9fe1a85ec53) & MASK
    h ^= h >> 33
    return h  # unsigned; floorMod/ushr do Kotlin sobre o mesmo padrão de bits

def estimate_range(club, pid, key, truth, prior, k, min_width):
    h = stable_hash(f"{club}:{pid}:{key}")
    bias_unit = (h % 2001) - 1000
    bias_milli = trunc_div(bias_unit * 8 * (1000 - k), 1000)
    center_milli = prior * 1000 + (truth - prior) * k + bias_milli
    extra = ((h >> 21) % 4) * (1000 - k) // 1000
    width = min_width + extra
    low = (center_milli - width * 500 + 500) // 1000  # floorDiv
    if low < 1: low = 1
    if low + width > 99: low = 99 - width
    return low, low + width

# Prior público de atributo por grupo de posição: regressão linear
# atributo = intercepto + inclinação*overall, coeficientes em milli
# medidos sobre a base v1 (n=4.431, sem o clube observador). Grupos
# juntam posições com perfil equivalente e amostra pequena/ausente na
# base: FB=RB/LB/RWB/LWB, WM=RM/LM, WG=RW/LW, ST=CF/ST. Só entram
# overall exato e posições públicas; nenhum atributo verdadeiro do alvo.
POSITION_GROUP = {
    "GK": "GK", "CB": "CB", "RB": "FB", "LB": "FB", "RWB": "FB",
    "LWB": "FB", "DM": "DM", "CM": "CM", "AM": "AM", "RM": "WM",
    "LM": "WM", "RW": "WG", "LW": "WG", "CF": "ST", "ST": "ST",
}
ATTRIBUTE_PRIOR_COEFFICIENTS = {
    "GK": {
        "finishing": (-12512, 325), "passing": (-6054, 898), "dribbling": (-17568, 566),
        "tackling": (-11139, 352), "heading": (12245, 855), "crossing": (-12115, 349),
        "technique": (-11095, 722), "pace": (16063, 442), "stamina": (20602, 545),
        "strength": (21157, 728), "agility": (22929, 606), "jumping": (21906, 669),
        "vision": (-1555, 776), "positioning": (3412, 979), "composure": (-9486, 1132),
        "workRate": (8579, 650), "leadership": (-3897, 999), "decisionMaking": (-5363, 952),
        "reflexes": (970, 1002), "handling": (-696, 997), "aerialReach": (21835, 800),
        "oneOnOne": (1552, 980), "distribution": (-6168, 953),
    },
    "CB": {
        "finishing": (-31965, 932), "passing": (-6503, 994), "dribbling": (-26892, 1123),
        "tackling": (15798, 847), "heading": (23693, 756), "crossing": (-26762, 976),
        "technique": (-16662, 1058), "pace": (17675, 682), "stamina": (34159, 574),
        "strength": (30131, 683), "agility": (20865, 589), "jumping": (25405, 637),
        "vision": (-16429, 1035), "positioning": (17444, 826), "composure": (5068, 955),
        "workRate": (26712, 676), "leadership": (-271, 931), "decisionMaking": (-5647, 995),
    },
    "FB": {
        "finishing": (-64948, 1526), "passing": (-6479, 1049), "dribbling": (-22657, 1249),
        "tackling": (18339, 732), "heading": (12371, 806), "crossing": (20947, 768),
        "technique": (-14360, 1146), "pace": (45925, 472), "stamina": (29426, 696),
        "strength": (11647, 780), "agility": (45897, 440), "jumping": (28491, 614),
        "vision": (-16111, 1131), "positioning": (13060, 834), "composure": (7769, 893),
        "workRate": (16772, 794), "leadership": (1613, 895), "decisionMaking": (-4181, 1012),
    },
    "DM": {
        "finishing": (-27326, 1065), "passing": (9154, 908), "dribbling": (640, 899),
        "tackling": (24404, 714), "heading": (26225, 684), "crossing": (-8895, 902),
        "technique": (4554, 907), "pace": (25947, 566), "stamina": (31363, 683),
        "strength": (38852, 501), "agility": (28880, 561), "jumping": (33757, 533),
        "vision": (8786, 890), "positioning": (13758, 864), "composure": (1437, 1014),
        "workRate": (32261, 633), "leadership": (2301, 907), "decisionMaking": (4973, 953),
    },
    "CM": {
        "finishing": (-38417, 1342), "passing": (15990, 837), "dribbling": (11013, 855),
        "tackling": (2481, 879), "heading": (11948, 828), "crossing": (7786, 822),
        "technique": (13791, 842), "pace": (44164, 374), "stamina": (37421, 588),
        "strength": (10760, 810), "agility": (56787, 264), "jumping": (33651, 539),
        "vision": (18723, 798), "positioning": (13473, 841), "composure": (695, 1015),
        "workRate": (12073, 847), "leadership": (-5049, 986), "decisionMaking": (9705, 907),
    },
    "AM": {
        "finishing": (-14505, 1125), "passing": (14048, 881), "dribbling": (24504, 754),
        "tackling": (26727, 265), "heading": (15538, 729), "crossing": (27459, 633),
        "technique": (19774, 811), "pace": (60789, 188), "stamina": (34931, 568),
        "strength": (26440, 491), "agility": (51868, 396), "jumping": (39455, 439),
        "vision": (13099, 921), "positioning": (4539, 970), "composure": (-1139, 1048),
        "workRate": (34186, 441), "leadership": (-6451, 1005), "decisionMaking": (6470, 978),
    },
    "WM": {
        "finishing": (-34566, 1367), "passing": (14461, 794), "dribbling": (5719, 984),
        "tackling": (6976, 568), "heading": (4182, 898), "crossing": (28550, 647),
        "technique": (10805, 878), "pace": (46810, 493), "stamina": (20664, 792),
        "strength": (15552, 697), "agility": (23834, 784), "jumping": (20245, 734),
        "vision": (15732, 778), "positioning": (-7657, 1105), "composure": (6584, 900),
        "workRate": (17656, 719), "leadership": (-8679, 1025), "decisionMaking": (9992, 856),
    },
    "WG": {
        "finishing": (-16624, 1177), "passing": (7196, 884), "dribbling": (14491, 888),
        "tackling": (15956, 318), "heading": (4352, 872), "crossing": (33310, 573),
        "technique": (13686, 850), "pace": (44655, 529), "stamina": (23651, 726),
        "strength": (9416, 727), "agility": (37397, 623), "jumping": (23508, 673),
        "vision": (3973, 941), "positioning": (-312, 1013), "composure": (-4005, 1044),
        "workRate": (15679, 704), "leadership": (-2858, 930), "decisionMaking": (169, 990),
    },
    "ST": {
        "finishing": (8157, 951), "passing": (-4083, 938), "dribbling": (28741, 608),
        "tackling": (13485, 285), "heading": (16941, 827), "crossing": (9514, 647),
        "technique": (12717, 768), "pace": (56482, 299), "stamina": (28869, 638),
        "strength": (22027, 729), "agility": (51808, 322), "jumping": (36909, 525),
        "vision": (-8896, 1021), "positioning": (11247, 933), "composure": (4028, 974),
        "workRate": (28609, 577), "leadership": (-5085, 993), "decisionMaking": (-2476, 999),
    },
}

def prior_attribute(player, name):
    """Prior inteiro idêntico ao ScoutingAttributePrior do núcleo."""
    def one(group):
        intercept, slope = ATTRIBUTE_PRIOR_COEFFICIENTS[group][name]
        return intercept + slope * player["overall"]

    primary_group = POSITION_GROUP[player["primaryPosition"]]
    primary = one(primary_group)
    secondary = []
    for position in player.get("secondaryPositions") or []:
        group = POSITION_GROUP[position]
        # Goleiro e linha nunca se misturam; atributo de goleiro só tem
        # coeficiente no grupo GK.
        if (primary_group == "GK") != (group == "GK"):
            continue
        if name in ATTRIBUTE_PRIOR_COEFFICIENTS[group]:
            secondary.append(one(group))
    if secondary:
        milli = trunc_div(
            3 * primary + trunc_div(sum(secondary), len(secondary)), 4)
    else:
        milli = primary
    return max(1, min(99, (milli + 500) // 1000))

def position_prior_measurement(players):
    """Média/dispersão de atributo-overall e regressão por grupo."""
    values = {}
    counts = {}
    for player in players:
        group = POSITION_GROUP[player["primaryPosition"]]
        counts[group] = counts.get(group, 0) + 1
        for name, truth in attrs_of(player):
            values.setdefault((group, name), []).append(
                (player["overall"], truth))
    out = {}
    for group in ATTRIBUTE_PRIOR_COEFFICIENTS:
        out[group] = {"jogadores": counts.get(group, 0), "atributos": {}}
        for name in ATTRIBUTE_PRIOR_COEFFICIENTS[group]:
            pairs = values[(group, name)]
            deltas = [truth - overall for overall, truth in pairs]
            mean_overall = statistics.mean(x for x, _ in pairs)
            mean_truth = statistics.mean(y for _, y in pairs)
            slope = (
                sum((x - mean_overall) * (y - mean_truth) for x, y in pairs)
                / sum((x - mean_overall) ** 2 for x, _ in pairs)
            )
            intercept = mean_truth - slope * mean_overall
            residuals = [y - (intercept + slope * x) for x, y in pairs]
            out[group]["atributos"][name] = {
                "delta_media": round(statistics.mean(deltas), 2),
                "delta_desvio": round(statistics.pstdev(deltas), 2),
                "intercepto": round(intercept, 3),
                "inclinacao": round(slope, 3),
                "residuo_desvio": round(statistics.pstdev(residuals), 2),
            }
    return out

def prior_potential(overall, age):
    # Tabela calibrada pela réplica (média potencial-overall da base v1
    # por faixa etária, arredondada); a anterior era 10/8/6/4/2/0/-2.
    bonus = 14 if age <= 18 else 11 if age <= 20 else 9 if age <= 22 else \
        6 if age <= 24 else 4 if age <= 27 else 1 if age <= 30 else 0
    return max(1, min(99, overall + bonus))

def min_pot_width(k): return 2 + 22 * (1000 - k) // 1000
def min_attr_width(k): return 2 + 18 * (1000 - k) // 1000
def max_conf(k): return 5 + 90 * k // 1000

SPEC = {"casa": 1500, "tatico": 1250, "geral": 1000, "errada": 800}
SPEC_WAGE = {"casa": 1150, "tatico": 1250, "geral": 1000, "errada": 1150}
REGION = {"casa": 1250, "mundial": 1000, "estranha": 800}

def raw_gain(level, spec, region):
    return LEVEL_GAIN[level-1] * SPEC[spec] // 1000 * REGION[region] // 1000

def observe(k, raw):
    if k >= 1000: return 1000
    return min(1000, k + max(1, raw * (1000 - k) // 1000))

def decay(k, days=1):
    for _ in range(days):
        k = k * 992 // 1000
    return k

def wage(level, spec, world=False):
    w = LEVEL_WAGE[level-1] * SPEC_WAGE[spec] // 1000
    return w * 1100 // 1000 if world else w

def attrs_of(p):
    a = p["attributes"]; out = []
    for group in ("technical", "physical", "mental"):
        out += list(a[group].items())
    if a.get("goalkeeper"):
        out += list(a["goalkeeper"].items())
    return out

def estimate_stats(players, club, k, attribute_prior="posicao"):
    pot_w, pot_err, pot_cov, pot_bias = [], [], 0, []
    att_w, att_err, att_cov, att_n = [], [], 0, 0
    for p in players:
        lo, hi = estimate_range(club, p["id"], "potential", p["potential"],
                                prior_potential(p["overall"], p["age"]), k,
                                min_pot_width(k))
        pot_w.append(hi - lo); pot_err.append(abs((lo+hi)/2 - p["potential"]))
        pot_bias.append((lo+hi)/2 - p["potential"])
        pot_cov += lo <= p["potential"] <= hi
        for name, truth in attrs_of(p):
            prior = (prior_attribute(p, name)
                     if attribute_prior == "posicao" else p["overall"])
            lo, hi = estimate_range(club, p["id"], name, truth, prior,
                                    k, min_attr_width(k))
            att_w.append(hi - lo); att_err.append(abs((lo+hi)/2 - truth))
            att_cov += lo <= truth <= hi; att_n += 1
    n = len(players)
    return {
        "k": k, "confianca": max_conf(k),
        "pot_largura": round(statistics.mean(pot_w), 2),
        "pot_erro_centro": round(statistics.mean(pot_err), 2),
        "pot_vies": round(statistics.mean(pot_bias), 2),
        "pot_cobertura_%": round(100 * pot_cov / n, 1),
        "attr_largura": round(statistics.mean(att_w), 2),
        "attr_erro_centro": round(statistics.mean(att_err), 2),
        "attr_cobertura_%": round(100 * att_cov / att_n, 1),
    }

def mission_k(level, spec, region, days, targets=12):
    """Conhecimento médio/mínimo dos alvos com rotação e decaimento."""
    raw = raw_gain(level, spec, region)
    cap = 2 + level
    ks = [0] * targets; obs = [0] * targets
    for day in range(days):
        start = (day * cap) % targets
        seen = {(start + i) % targets for i in range(min(cap, targets))}
        for i in range(targets):
            if i in seen:
                ks[i] = observe(ks[i], raw); obs[i] += 1
            elif obs[i] > 0:
                ks[i] = decay(ks[i])
    return ks, obs

def main():
    data = json.loads((ROOT / "dados/pacote-v1.json").read_text())
    club = "middlesbrough"
    players = [p for p in data["players"] if p.get("clubId") != club]
    out = {"jogadores": len(players), "clube_observador": club}

    out["prior_posicao_medicao"] = position_prior_measurement(players)
    print("== Prior de atributo por posição: jogadores por grupo ==")
    print({group: row["jogadores"]
           for group, row in out["prior_posicao_medicao"].items()})

    print(f"\n== Estimativas por conhecimento (n={len(players)}) ==")
    out["por_k"] = []
    out["prior_posicao_antes_depois"] = []
    for k in (0, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000):
        s = estimate_stats(players, club, k); out["por_k"].append(s)
        before = estimate_stats(players, club, k, attribute_prior="overall")
        out["prior_posicao_antes_depois"].append({
            "k": k,
            "antes": {key: before[key] for key in (
                "attr_largura", "attr_erro_centro", "attr_cobertura_%")},
            "depois": {key: s[key] for key in (
                "attr_largura", "attr_erro_centro", "attr_cobertura_%")},
        })
        print(s)
    print("\n== Atributos antes (prior=overall) -> depois (prior por posição) ==")
    for row in out["prior_posicao_antes_depois"]:
        print(row)

    print("\n== Potencial por idade, k=0 (prior) e k=500 ==")
    out["por_idade"] = {}
    for label, lo_age, hi_age in (("<=20",0,20),("21-24",21,24),("25-29",25,29),("30+",30,99)):
        sub = [p for p in players if lo_age <= p["age"] <= hi_age]
        out["por_idade"][label] = {f"k{k}": estimate_stats(sub, club, k) for k in (0,500)}
        print(label, len(sub), out["por_idade"][label])

    print("\n== Observação direta diária: k após N dias ==")
    out["direta"] = {}
    for spec in SPEC:
        for region in REGION:
            row = {}
            for level in range(1, 6):
                raw = raw_gain(level, spec, region); k = 0; marks = {}
                for day in range(1, 57):
                    k = observe(k, raw)
                    if day in (7, 14, 28, 56): marks[day] = k
                row[level] = {"raw": raw, **marks}
            out["direta"][f"{spec}/{region}"] = row
            print(spec, region, {l: (r["raw"], r[7], r[14], r[28], r[56]) for l, r in row.items()})

    print("\n== Missão 12 alvos (rotação+decaimento): k médio/mín, úteis conf>=50, custo/útil ==")
    out["missao"] = {}
    for spec in ("casa", "geral", "tatico", "errada"):
        for region in ("casa", "mundial", "estranha"):
            for days in (28, 56):
                row = {}
                for level in range(1, 6):
                    ks, obs = mission_k(level, spec, region, days)
                    useful = sum(1 for k in ks if max_conf(k) >= 50)
                    cost = wage(level, spec, world=(region == "mundial")) * days / 7
                    row[level] = {
                        "k_medio": round(statistics.mean(ks)), "k_min": min(ks),
                        "obs_alvo": round(statistics.mean(obs), 1),
                        "uteis_conf50": useful,
                        "custo_missao": round(cost),
                        "custo_por_util": round(cost / useful) if useful else None,
                    }
                out["missao"][f"{spec}/{region}/{days}d"] = row
                print(spec, region, days, {l: (r["k_medio"], r["k_min"], r["uteis_conf50"], r["custo_por_util"]) for l, r in row.items()})

    print("\n== Decaimento sem observar ==")
    out["decaimento"] = {}
    for k0 in (300, 500, 800, 1000):
        row = {d: decay(k0, d) for d in (30, 60, 90, 180, 365)}
        out["decaimento"][k0] = row; print(k0, row)

    print("\n== Salário semanal / custo anual ==")
    out["salarios"] = {}
    for spec in SPEC:
        row = {l: wage(l, spec) for l in range(1, 6)}
        out["salarios"][spec] = row; print(spec, row, "anual N5:", row[5]*52)

    (ROOT / "tools/replica-olheiro-resultado.json").write_text(
        json.dumps(out, indent=1, ensure_ascii=False))
    print("\nJSON: tools/replica-olheiro-resultado.json")

if __name__ == "__main__":
    main()
