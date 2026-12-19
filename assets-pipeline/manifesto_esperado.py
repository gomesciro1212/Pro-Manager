#!/usr/bin/env python3
"""Manifesto esperado de assets do remaster, gerado da base v1.

Nenhum asset é inventado aqui: cada entrada é um ID exato da base
(escudo por clube, miniface por jogador) com destino canônico e
prioridade de cobertura. Cobertura real continua DESCONHECIDA até o
transporte auditado a partir de checkout completo do Pro Manager atual
(main + branches dos PRs #6/#7 como fontes declaradas separadas).
Nunca fonte do Pro Soccer.

Prioridade de miniface (proxy declarado, não escalação real — a base não
traz titulares): XI provável por clube num 4-3-3 por posição primária e
overall (tier 1), restante do grupo de jogo de 18 (tier 2), resto do
elenco (tier 3) e agentes livres por overall (tier 4). Escudo: tier 1
para clube de liga, ordenado por reputação; clube só de Estadual entra
em tier 2 quando a fonte declarar os IDs (--estaduais), nunca inventado.

Uso:
  python3 manifesto_esperado.py --pacote ../dados/pacote-v1.json \
      --saida manifesto-esperado-v1.json [--estaduais estaduais.json]
  estaduais.json: [{"id": "...", "nome": "...", "estadual": "..."}, ...]
"""
import argparse, hashlib, json, re, sys
from collections import Counter, defaultdict
from pathlib import Path

SCHEMA = "pro-manager-remaster/assets-esperados-v1"
ID_RE = re.compile(r"^[a-z0-9]+(?:_[a-z0-9]+)*$")
# XI provável 4-3-3: vagas por posição primária aceita, em ordem.
VAGAS_XI = [("GK",), ("RB",), ("CB",), ("CB",), ("LB",),
            ("DM", "CM"), ("CM", "DM", "AM"), ("AM", "CM"),
            ("RW", "RM"), ("ST", "CF"), ("LW", "LM")]
STATUS = "desconhecida-ate-transporte-auditado"


def _erro(msg):
    raise ValueError(msg)


def validar_pacote(p):
    clubes, jogadores, ligas = p.get("clubs"), p.get("players"), p.get("leagues")
    if not all(isinstance(x, list) for x in (clubes, jogadores, ligas)):
        _erro("pacote sem clubs/players/leagues")
    for nome, itens in (("clube", clubes), ("jogador", jogadores), ("liga", ligas)):
        ids = [x.get("id") for x in itens]
        if len(ids) != len(set(ids)):
            _erro(f"ID de {nome} duplicado no pacote")
        for i in ids:
            if not i or not ID_RE.match(i):
                _erro(f"ID de {nome} fora do padrão canônico: {i!r}")
    liga_ids = {l["id"] for l in ligas}
    clube_ids = {c["id"] for c in clubes}
    for c in clubes:
        if c.get("leagueId") not in liga_ids:
            _erro(f"clube {c['id']} com liga desconhecida {c.get('leagueId')!r}")
    for j in jogadores:
        if j.get("clubId") and j["clubId"] not in clube_ids:
            _erro(f"jogador {j['id']} com clube desconhecido {j['clubId']!r}")
        if not isinstance(j.get("overall"), int):
            _erro(f"jogador {j['id']} sem overall inteiro")
    return clubes, jogadores, ligas


def _xi_provavel(elenco):
    """IDs do XI provável (proxy 4-3-3 por posição primária/overall)."""
    restantes = sorted(elenco, key=lambda j: (-j["overall"], j["id"]))
    xi = []
    for vagas in VAGAS_XI:
        escolha = next((j for j in restantes
                        if j.get("primaryPosition") in vagas), None)
        if escolha is None and restantes:
            escolha = restantes[0]
        if escolha is not None:
            xi.append(escolha["id"])
            restantes.remove(escolha)
    return set(xi)


def _fonte_esperada(tipo, liga_id):
    """Fonte declarada onde o asset PODE existir; não é promessa de cobertura."""
    if tipo == "escudos":
        if liga_id == "ligue_1":
            return []  # sem pasta de escudos no jogo atual (verificação 17 dez)
        if liga_id == "estadual":
            return ["pr7-calendario-brasileirao-estaduais"]
        return ["main"]
    if liga_id == "brasileirao":
        return ["main", "pr6-minifaces-brasileirao"]
    if liga_id == "ligue_1":
        return []  # liga nova na base v1; nenhuma fonte declarada
    return ["main"]


def gerar(pacote, estaduais=None):
    clubes, jogadores, ligas = validar_pacote(pacote)
    liga_nome = {l["id"]: l.get("name") for l in ligas}
    clube_por_id = {c["id"]: c for c in clubes}
    por_clube = defaultdict(list)
    livres = []
    for j in jogadores:
        (por_clube[j["clubId"]] if j.get("clubId") else livres).append(j)

    entradas = []
    # Escudos de liga: tier 1, reputação desc.
    ordenados = sorted(clubes, key=lambda c: (-(c.get("reputation") or 0), c["id"]))
    for rank, c in enumerate(ordenados, 1):
        entradas.append({
            "tipo": "escudos", "id": c["id"], "nome": c.get("name"),
            "ligaId": c["leagueId"], "liga": liga_nome.get(c["leagueId"]),
            "clubeId": c["id"],
            "destinoCanonico": f"assets/escudos/{c['id']}.png",
            "prioridade": {"tier": 1, "rankGlobal": rank},
            "fonteEsperada": _fonte_esperada("escudos", c["leagueId"]),
            "statusCobertura": STATUS, "rightsTier": "personal-only"})
    # Escudos só de Estadual: só com fonte declarada, ID nunca inventado.
    estaduais = estaduais or []
    vistos = {c["id"] for c in clubes}
    for e in estaduais:
        if not e.get("id") or not ID_RE.match(e["id"]):
            _erro(f"clube de Estadual com ID inválido: {e.get('id')!r}")
        if e["id"] in vistos:
            _erro(f"clube de Estadual colide com ID existente: {e['id']}")
        vistos.add(e["id"])
    for rank, e in enumerate(sorted(estaduais, key=lambda x: x["id"]),
                             len(ordenados) + 1):
        entradas.append({
            "tipo": "escudos", "id": e["id"], "nome": e.get("nome"),
            "ligaId": "estadual", "liga": e.get("estadual") or "Estadual",
            "clubeId": e["id"],
            "destinoCanonico": f"assets/escudos/{e['id']}.png",
            "prioridade": {"tier": 2, "rankGlobal": rank},
            "fonteEsperada": _fonte_esperada("escudos", "estadual"),
            "statusCobertura": STATUS, "rightsTier": "personal-only"})

    # Minifaces: tier por papel provável no clube; rank global tier/overall.
    provisoria = []
    for clube_id, elenco in por_clube.items():
        xi = _xi_provavel(elenco)
        ordenado = sorted(elenco, key=lambda j: (-j["overall"], j["id"]))
        fora_xi = [j for j in ordenado if j["id"] not in xi]
        grupo18 = {j["id"] for j in fora_xi[:7]}
        for pos, j in enumerate(ordenado, 1):
            tier = 1 if j["id"] in xi else 2 if j["id"] in grupo18 else 3
            provisoria.append((tier, j, clube_id, pos, j["id"] in xi))
    for j in sorted(livres, key=lambda j: (-j["overall"], j["id"])):
        provisoria.append((4, j, None, None, False))
    provisoria.sort(key=lambda t: (t[0], -t[1]["overall"], t[1]["id"]))
    for rank, (tier, j, clube_id, pos_clube, titular) in enumerate(provisoria, 1):
        clube = clube_por_id.get(clube_id) if clube_id else None
        liga_id = clube["leagueId"] if clube else None
        entradas.append({
            "tipo": "minifaces", "id": j["id"], "nome": j.get("name"),
            "ligaId": liga_id, "liga": liga_nome.get(liga_id),
            "clubeId": clube_id, "overall": j["overall"],
            "posicao": j.get("primaryPosition"),
            "destinoCanonico": f"assets/minifaces/{j['id']}.png",
            "prioridade": {"tier": tier, "rankGlobal": rank,
                           "rankNoClubePorOverall": pos_clube,
                           "provavelTitularProxy": titular},
            "fonteEsperada": _fonte_esperada("minifaces", liga_id),
            "statusCobertura": STATUS, "rightsTier": "personal-only"})

    por_liga = {}
    for tipo in ("escudos", "minifaces"):
        cont = Counter(e["ligaId"] or "agente_livre"
                       for e in entradas if e["tipo"] == tipo)
        por_liga[tipo] = dict(sorted(cont.items()))
    tiers = {tipo: dict(sorted(Counter(
        e["prioridade"]["tier"] for e in entradas if e["tipo"] == tipo).items()))
        for tipo in ("escudos", "minifaces")}
    manifesto = {
        "schema": SCHEMA,
        "pacote": {"packageId": pacote.get("packageId"),
                   "contentVersion": pacote.get("contentVersion"),
                   "season": pacote.get("season"),
                   "checksumSha256": pacote.get("checksumSha256")},
        "fonteUnica": "Pro Manager atual (main + PR #6 + PR #7 declarados); "
                      "nunca Pro Soccer",
        "coberturaReal": STATUS,
        "resumo": {
            "escudosEsperados": sum(1 for e in entradas if e["tipo"] == "escudos"),
            "escudosLiga": len(clubes),
            "escudosEstadualDeclarados": len(estaduais),
            "escudosEstadualPendentesDeDeclaracao": max(0, 28 - len(estaduais)),
            "minifacesEsperadas": len(jogadores),
            "agentesLivres": len(livres),
            "porLiga": por_liga, "porTier": tiers,
            "semFonteDeclarada": {
                tipo: sum(1 for e in entradas
                          if e["tipo"] == tipo and not e["fonteEsperada"])
                for tipo in ("escudos", "minifaces")}},
        "entradas": entradas}
    canonico = json.dumps(manifesto, ensure_ascii=False, sort_keys=True,
                          separators=(",", ":")).encode("utf-8")
    manifesto["checksumSha256"] = hashlib.sha256(canonico).hexdigest()
    return manifesto


def carregar_esperados(caminho, formato):
    """IDs + metadados esperados de manifesto/pacote/base antiga/ids.json.

    Retorna ({"minifaces": [...], "escudos": [...]}, {(tipo, id): entrada}).
    """
    dados = json.loads(Path(caminho).expanduser().read_text(encoding="utf-8"))
    if formato == "manifesto":
        if dados.get("schema") != SCHEMA:
            _erro(f"manifesto esperado com schema inesperado: {dados.get('schema')!r}")
        entradas = dados["entradas"]
    elif formato == "pacote":
        entradas = gerar(dados)["entradas"]
    elif formato == "base":  # base-convertida.json (formato antigo)
        entradas = ([{"tipo": "minifaces", "id": j["id"]} for j in dados["jogadores"]]
                    + [{"tipo": "escudos", "id": c["id"]} for c in dados["clubes"]])
    else:  # ids.json {"minifaces": [...], "escudos": [...]}
        entradas = ([{"tipo": "minifaces", "id": i} for i in dados.get("minifaces", [])]
                    + [{"tipo": "escudos", "id": i} for i in dados.get("escudos", [])])
    meta, ids = {}, {"minifaces": [], "escudos": []}
    for e in entradas:
        chave = (e["tipo"], e["id"])
        if chave in meta:
            _erro(f"ID esperado duplicado: {e['tipo']}/{e['id']}")
        meta[chave] = e
        ids[e["tipo"]].append(e["id"])
    return ids, meta


def formato_de(args):
    for formato, caminho in (("manifesto", getattr(args, "manifesto_esperado", None)),
                             ("pacote", getattr(args, "pacote", None)),
                             ("base", getattr(args, "base", None)),
                             ("ids", getattr(args, "esperados", None))):
        if caminho:
            return formato, caminho
    return None, None


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--pacote", required=True, help="dados/pacote-v1.json")
    ap.add_argument("--saida", required=True)
    ap.add_argument("--estaduais",
                    help="JSON [{id,nome,estadual}] de fonte declarada (PR #7)")
    a = ap.parse_args()
    pacote = json.loads(Path(a.pacote).expanduser().read_text(encoding="utf-8"))
    estaduais = (json.loads(Path(a.estaduais).expanduser().read_text(encoding="utf-8"))
                 if a.estaduais else None)
    try:
        manifesto = gerar(pacote, estaduais)
    except ValueError as e:
        sys.exit(f"ERRO: {e}")
    Path(a.saida).expanduser().write_text(
        json.dumps(manifesto, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8")
    print(json.dumps({"saida": a.saida, "checksumSha256": manifesto["checksumSha256"],
                      **manifesto["resumo"]}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
