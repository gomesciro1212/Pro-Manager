#!/usr/bin/env python3
"""Validador e checksum do pacote de dados versionado do Pro Manager.

Regras compartilhadas com o validador do núcleo Kotlin (constantes de
calibração nomeadas aqui e lá; mudar uma exige mudar a outra).
Só biblioteca padrão.
"""
import hashlib
import json
import re
from collections import Counter, defaultdict

SCHEMA_VERSION = 1
# Calibração conservadora aprovada (documento-mestre §6).
OVERALL_MAXIMO = 92
JOGADORES_90_MAIS_EXATOS = 7
POTENCIAL_90_MAIS_MAXIMO = 12
POTENCIAL_88_MAIS_MAXIMO = 45
MESSI_ID = "mls_messi"
MESSI_OVERALL = 87
MESSI_POTENTIAL = 87
ELENCO_MINIMO = 25
ELENCO_MAXIMO = 27
POSICOES = {"GK", "RB", "CB", "LB", "RWB", "LWB", "DM", "CM", "AM", "RM",
            "LM", "RW", "LW", "CF", "ST"}
CAMPOS_JOGADOR = ["id", "name", "shortName", "age", "nationality", "clubId",
                  "primaryPosition", "secondaryPositions", "overall",
                  "potential", "marketValueEur", "weeklyWageEur", "heightCm",
                  "weightKg", "preferredFoot", "contractUntilSeasonYear",
                  "contractYearsRemaining", "attributes"]
CAMPOS_CLUBE = ["id", "name", "shortName", "leagueId", "countryName",
                "reputation", "primaryColorArgb", "secondaryColorArgb",
                "stadiumName", "stadiumCapacity", "transferBudgetEur",
                "initialCashEur", "operatingCostWeeklyEur",
                "weeklyWageBudgetEur", "fanLoyalty",
                "academyLevel",
                "sponsorName", "sponsorWeeklyIncomeEur", "ticketPriceEur",
                "foundedYear", "conference"]
CAMPOS_LIGA = ["id", "name", "countryCode", "countryName", "tier",
               "totalRounds", "clubIds"]
ATRIBUTOS = {
    "technical": ["finishing", "passing", "dribbling", "tackling",
                  "heading", "crossing", "technique"],
    "physical": ["pace", "stamina", "strength", "agility", "jumping"],
    "mental": ["vision", "positioning", "composure", "workRate",
               "leadership", "decisionMaking"],
    "goalkeeper": ["reflexes", "handling", "aerialReach", "oneOnOne",
                   "distribution"],
}
COR_RE = re.compile(r"^#[0-9A-Fa-f]{8}$")


def canonico(pacote):
    """JSON canônico sem o checksum: chaves ordenadas, compacto, UTF-8."""
    sem = {k: v for k, v in pacote.items() if k != "checksumSha256"}
    return json.dumps(sem, sort_keys=True, separators=(",", ":"),
                      ensure_ascii=False).encode("utf-8")


def checksum(pacote):
    return hashlib.sha256(canonico(pacote)).hexdigest()


def _duplicados(ids):
    return sorted(i for i, n in Counter(ids).items() if n > 1)


def validar(pacote):
    """Retorna lista de violações (vazia = válido). Nunca corrige nada."""
    erros = []
    if not isinstance(pacote, dict):
        return ["pacote não é um objeto JSON"]
    for campo in ["schemaVersion", "contentVersion", "packageId", "season",
                  "changelog", "retiredPlayerIds", "squadExceptions",
                  "leagues", "clubs", "players", "checksumSha256"]:
        if campo not in pacote:
            erros.append(f"campo obrigatório ausente no pacote: {campo}")
    if erros:
        return erros
    if pacote["schemaVersion"] != SCHEMA_VERSION:
        erros.append(f"schemaVersion {pacote['schemaVersion']} != {SCHEMA_VERSION}")
    if not isinstance(pacote["contentVersion"], int) or pacote["contentVersion"] < 1:
        erros.append("contentVersion deve ser inteiro >= 1")
    if pacote["checksumSha256"] != checksum(pacote):
        erros.append("checksumSha256 divergente do conteúdo")

    ligas, clubes, jogadores = pacote["leagues"], pacote["clubs"], pacote["players"]
    for rotulo, registros, campos in [("liga", ligas, CAMPOS_LIGA),
                                      ("clube", clubes, CAMPOS_CLUBE),
                                      ("jogador", jogadores, CAMPOS_JOGADOR)]:
        for reg in registros:
            for campo in campos:
                if campo not in reg:
                    erros.append(f"{rotulo} {reg.get('id', '?')}: campo ausente {campo}")
        for dup in _duplicados([r.get("id") for r in registros]):
            erros.append(f"ID de {rotulo} duplicado: {dup}")

    liga_ids = {l.get("id") for l in ligas}
    clube_ids = {c.get("id") for c in clubes}
    clube_por_id = {c.get("id"): c for c in clubes}
    for liga in ligas:
        for cid in liga.get("clubIds", []):
            if cid not in clube_ids:
                erros.append(f"liga {liga['id']}: clubId inexistente {cid}")
            elif clube_por_id[cid].get("leagueId") != liga["id"]:
                erros.append(f"liga {liga['id']}: clube {cid} declara outra liga")
        declarados = {c.get("id") for c in clubes if c.get("leagueId") == liga.get("id")}
        if set(liga.get("clubIds", [])) != declarados:
            erros.append(f"liga {liga['id']}: clubIds não bate com clubes da liga")
    for clube in clubes:
        if clube.get("leagueId") not in liga_ids:
            erros.append(f"clube {clube.get('id')}: liga inexistente {clube.get('leagueId')}")
        if not (isinstance(clube.get("reputation"), int) and 1 <= clube["reputation"] <= 100):
            erros.append(f"clube {clube.get('id')}: reputação fora de 1..100")
        for campo in ["primaryColorArgb", "secondaryColorArgb"]:
            if not COR_RE.match(str(clube.get(campo, ""))):
                erros.append(f"clube {clube.get('id')}: {campo} não é #AARRGGBB")
        if (clube.get("transferBudgetEur") or 0) < 0 or (clube.get("weeklyWageBudgetEur") or 0) < 0:
            erros.append(f"clube {clube.get('id')}: orçamento negativo")
        if (clube.get("initialCashEur") or 0) < 0:
            erros.append(f"clube {clube.get('id')}: caixa inicial negativo")
        if (clube.get("operatingCostWeeklyEur") or 0) < 0:
            erros.append(f"clube {clube.get('id')}: custo operacional negativo")

    elencos = Counter()
    for jog in jogadores:
        jid = jog.get("id", "?")
        if jog.get("clubId") is not None:
            if jog["clubId"] not in clube_ids:
                erros.append(f"jogador {jid}: clube inexistente {jog['clubId']}")
            else:
                elencos[jog["clubId"]] += 1
        if jog.get("primaryPosition") not in POSICOES:
            erros.append(f"jogador {jid}: posição inválida {jog.get('primaryPosition')}")
        for pos in jog.get("secondaryPositions") or []:
            if pos not in POSICOES or pos == jog.get("primaryPosition"):
                erros.append(f"jogador {jid}: posição secundária inválida {pos}")
        if not (isinstance(jog.get("age"), int) and 14 <= jog["age"] <= 60):
            erros.append(f"jogador {jid}: idade fora de 14..60")
        if not (isinstance(jog.get("overall"), int) and 1 <= jog["overall"] <= OVERALL_MAXIMO):
            erros.append(f"jogador {jid}: overall fora de 1..{OVERALL_MAXIMO}")
        if not (isinstance(jog.get("potential"), int) and 1 <= jog["potential"] <= 99):
            erros.append(f"jogador {jid}: potencial fora de 1..99")
        if isinstance(jog.get("age"), int) and isinstance(jog.get("potential"), int) and isinstance(jog.get("overall"), int) and jog["age"] <= 30 and jog["potential"] < jog["overall"]:
            erros.append(f"jogador {jid}: potencial < overall com idade <= 30")
        if (jog.get("marketValueEur") or 0) < 0 or (jog.get("weeklyWageEur") or 0) < 0:
            erros.append(f"jogador {jid}: valor/salário negativo")
        if jog.get("preferredFoot") not in ("RIGHT", "LEFT", "BOTH"):
            erros.append(f"jogador {jid}: pé preferido inválido")
        attrs = jog.get("attributes") or {}
        for bloco, campos in ATRIBUTOS.items():
            if bloco == "goalkeeper":
                if jog.get("primaryPosition") == "GK" and attrs.get(bloco) is None:
                    erros.append(f"jogador {jid}: goleiro sem bloco goalkeeper")
                if jog.get("primaryPosition") != "GK" and attrs.get(bloco) is not None:
                    erros.append(f"jogador {jid}: linha com bloco goalkeeper")
                if attrs.get(bloco) is None:
                    continue
            if bloco not in attrs or attrs[bloco] is None:
                erros.append(f"jogador {jid}: bloco de atributos ausente {bloco}")
                continue
            for campo in campos:
                valor = attrs[bloco].get(campo)
                if not isinstance(valor, int) or not (1 <= valor <= 99):
                    erros.append(f"jogador {jid}: atributo {bloco}.{campo} inválido")

    excecoes = {e["clubId"]: e for e in pacote["squadExceptions"]}
    for clube in clubes:
        tamanho = elencos[clube.get("id")]
        if ELENCO_MINIMO <= tamanho <= ELENCO_MAXIMO:
            if clube.get("id") in excecoes:
                erros.append(f"clube {clube.get('id')}: exceção desnecessária "
                             f"(elenco {tamanho} dentro da faixa)")
            continue
        exc = excecoes.get(clube.get("id"))
        if exc is None:
            erros.append(f"clube {clube.get('id')}: elenco {tamanho} fora de "
                         f"{ELENCO_MINIMO}-{ELENCO_MAXIMO} sem exceção listada")
        elif exc.get("size") != tamanho or not exc.get("reason"):
            erros.append(f"clube {clube.get('id')}: exceção não bate com elenco "
                         f"{tamanho} ou sem motivo")
    for cid in excecoes:
        if cid not in clube_ids:
            erros.append(f"exceção de elenco para clube inexistente {cid}")

    n90 = sum(1 for j in jogadores if (j.get("overall") or 0) >= 90)
    if n90 != JOGADORES_90_MAIS_EXATOS:
        erros.append(f"jogadores 90+: {n90}, esperado exatamente "
                     f"{JOGADORES_90_MAIS_EXATOS}")
    pot90 = sum(1 for j in jogadores if (j.get("potential") or 0) >= 90)
    if pot90 > POTENCIAL_90_MAIS_MAXIMO:
        erros.append(f"potencial 90+: {pot90} > {POTENCIAL_90_MAIS_MAXIMO}")
    pot88 = sum(1 for j in jogadores if (j.get("potential") or 0) >= 88)
    if pot88 > POTENCIAL_88_MAIS_MAXIMO:
        erros.append(f"potencial 88+: {pot88} > {POTENCIAL_88_MAIS_MAXIMO}")
    for jog in jogadores:
        if jog.get("id") == MESSI_ID and (jog.get("overall") != MESSI_OVERALL
                                      or jog.get("potential") != MESSI_POTENTIAL):
            erros.append(f"Messi {jog.get('overall')}/{jog.get('potential')} != "
                         f"{MESSI_OVERALL}/{MESSI_POTENTIAL}")
    aposentados = set(pacote["retiredPlayerIds"])
    vivos = {j.get("id") for j in jogadores}
    for rid in sorted(aposentados & vivos):
        erros.append(f"ID aposentado reutilizado: {rid}")
    return erros


def contagens_por_liga(pacote):
    clube_liga = {c.get("id"): c.get("leagueId") for c in pacote["clubs"]}
    resultado = {}
    for liga in pacote["leagues"]:
        jogadores = [j for j in pacote["players"]
                     if clube_liga.get(j.get("clubId")) == liga.get("id")]
        resultado[liga["id"]] = {
            "clubes": len(liga.get("clubIds") or []),
            "jogadores": len(jogadores),
            "overall90": sum(1 for j in jogadores if (j.get("overall") or 0) >= 90),
            "potencial88": sum(1 for j in jogadores if (j.get("potential") or 0) >= 88),
            "potencial90": sum(1 for j in jogadores if (j.get("potential") or 0) >= 90),
        }
    livres = [j for j in pacote["players"] if j.get("clubId") is None]
    resultado["agentes_livres"] = {
        "clubes": 0, "jogadores": len(livres),
        "overall90": sum(1 for j in livres if (j.get("overall") or 0) >= 90),
        "potencial88": sum(1 for j in livres if (j.get("potential") or 0) >= 88),
        "potencial90": sum(1 for j in livres if (j.get("potential") or 0) >= 90),
    }
    return resultado
