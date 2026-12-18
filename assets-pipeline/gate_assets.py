#!/usr/bin/env python3
"""Gate automático de assets transportados do Pro Manager ATUAL.

Árvore canônica (gerada pelo transporte, nunca editada à mão):
  <raiz>/minifaces/<playerId>.png
  <raiz>/escudos/<clubId>.png
  <raiz>/manifesto.json          (gerado por transportar_assets.py)

Resolução por ID exato: sem aliases, sem registro manual em código. O gate
falha (exit 1) com: órfão (arquivo sem ID esperado), faltante é reportado
(não falha por padrão — cobertura parcial é estado válido com fallback;
use --exigir-cobertura-total para falhar), duplicado por hash SHA-256,
nome fora do padrão <id>.png, PNG inválido, manifesto divergente/ausente
para arquivo presente, entrada de manifesto sem arquivo.

Enquadramento de miniface (padrão: só rosto/cabeça e ombros; corpo inteiro
é rejeitado ou recortado com verificação — documento-mestre §7): heurística
de triagem sobre o mapa alfa (pngutil.metricas_enquadramento). Suspeita vai
para QUARENTENA (falha o gate salvo --permitir-quarentena) para revisão
visual humana; passar na heurística NÃO é aceite final de enquadramento
nem de identidade — identidade se confere na fonte (nome+clube+idade) e
amostra visual é obrigatória antes de fechar o transporte.

Limiares iniciais (calibrar com amostra real transportada e registrar):
  - sem transparência possível e razão opaca > 0,98 -> quarentena
  - figura estreita (bbox largura <= 0,55) ocupando altura >= 0,95 até a
    base (>= 0,97) -> sinal de corpo inteiro -> quarentena
  - metade inferior esparsa (densidade < 0,18) com altura total >= 0,95
    e faixa da base estreita (largura <= 0,45) -> pernas -> quarentena
  - massa concentrada embaixo (participação da metade inferior > 0,65)
    -> quarentena
  - PNG não decodificável pela stdlib -> quarentena (converter e revalidar)

Uso:
  python3 gate_assets.py --raiz ./assets-transportados \
      --manifesto-esperado manifesto-esperado-v1.json [--relatorio gate.json]
  python3 gate_assets.py --raiz ... --pacote ../dados/pacote-v1.json
  python3 gate_assets.py --raiz ... --base ../dados/base-convertida.json
  python3 gate_assets.py --raiz ... --esperados ids.json
  ids.json: {"minifaces": ["id", ...], "escudos": ["id", ...]}

Com manifesto/pacote, o relatório traz cobertura por liga e por clube,
faltantes priorizados (tier/rank do manifesto) e quarentena com
liga/clube. Cobertura parcial continua válida com fallback; órfão,
duplicado, quarentena e manifesto divergente falham o gate.
"""
import argparse, hashlib, json, re, sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from manifesto_esperado import carregar_esperados, formato_de
from pngutil import cabecalho, metricas_enquadramento, PngInvalido, PngNaoSuportado

TIPOS = ("minifaces", "escudos")
ID_RE = re.compile(r"^[a-z0-9]+(?:_[a-z0-9]+)*$")


def esperados_de(a):
    formato, caminho = formato_de(a)
    try:
        return carregar_esperados(caminho, formato)
    except (ValueError, KeyError, json.JSONDecodeError) as e:
        sys.exit(f"esperados inválidos ({caminho}): {e}")


def _rank(meta, tipo, id_):
    prio = meta.get((tipo, id_), {}).get("prioridade") or {}
    return (prio.get("tier", 99), prio.get("rankGlobal", 10 ** 9), id_)


def _cobertura(meta, tipo, presentes):
    """Cobertura por liga e por clube a partir dos metadados esperados."""
    por_liga, por_clube = {}, {}
    for (t, id_), e in meta.items():
        if t != tipo:
            continue
        liga = e.get("ligaId") or "agente_livre"
        clube = e.get("clubeId") or "agente_livre"
        for destino, chave in ((por_liga, liga), (por_clube, clube)):
            d = destino.setdefault(chave, {"esperados": 0, "presentes": 0})
            d["esperados"] += 1
            d["presentes"] += id_ in presentes
    for destino in (por_liga, por_clube):
        for d in destino.values():
            d["faltantes"] = d["esperados"] - d["presentes"]
            d["cobertura"] = round(d["presentes"] / d["esperados"], 4)
    return dict(sorted(por_liga.items())), dict(sorted(por_clube.items()))


def motivos_quarentena(cab, met):
    motivos = []
    if met.get("opacos", 0) == 0:
        return ["imagem totalmente transparente"]
    if met["razaoOpaca"] > 0.98:
        motivos.append("sem área transparente (fundo opaco; enquadramento "
                       "não verificável)")
    if (met["bboxLarguraRel"] <= 0.55 and met["bboxAlturaRel"] >= 0.95
            and met["bboxBaseRel"] >= 0.97):
        motivos.append("figura estreita ocupando a altura toda até a base "
                       "(sinal de corpo inteiro)")
    if (met["densidadeMetadeInferior"] < 0.18 and met["bboxAlturaRel"] >= 0.95
            and met["larguraFaixaBase10"] <= 0.45):
        motivos.append("metade inferior esparsa com base estreita (sinal de pernas)")
    if met["participacaoMetadeInferior"] > 0.65:
        motivos.append("massa opaca concentrada na metade inferior")
    return motivos


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--raiz", required=True)
    ap.add_argument("--manifesto-esperado",
                    help="manifesto-esperado-v1.json (IDs + prioridade)")
    ap.add_argument("--pacote", help="dados/pacote-v1.json (gera esperados)")
    ap.add_argument("--base", help="base-convertida.json (formato antigo)")
    ap.add_argument("--esperados", help="JSON {minifaces:[], escudos:[]}")
    ap.add_argument("--relatorio", help="grava relatório JSON neste caminho")
    ap.add_argument("--exigir-cobertura-total", action="store_true")
    ap.add_argument("--permitir-quarentena", action="store_true",
                    help="quarentena vira aviso (só para relatório, não para fechar)")
    a = ap.parse_args()
    if not formato_de(a)[0]:
        ap.error("informe --manifesto-esperado, --pacote, --base ou --esperados")
    raiz = Path(a.raiz).expanduser()
    esperado, meta = esperados_de(a)

    manifesto = {}
    caminho_man = raiz / "manifesto.json"
    if caminho_man.exists():
        man = json.loads(caminho_man.read_text(encoding="utf-8"))
        for e in man.get("assets", []):
            manifesto[(e["tipo"], e["id"])] = e

    rel = {"raiz": str(raiz), "tipos": {}, "erros": [], "quarentena": []}
    hashes = defaultdict(list)
    for tipo in TIPOS:
        pasta = raiz / tipo
        arquivos = sorted(p for p in pasta.rglob("*") if p.is_file()) \
            if pasta.is_dir() else []
        presentes, invalidos, dimensoes = {}, [], defaultdict(int)
        for p in arquivos:
            rel_path = str(p.relative_to(raiz))
            if p.parent != pasta or p.suffix != ".png" or not ID_RE.match(p.stem):
                invalidos.append({"arquivo": rel_path,
                                  "motivo": "fora do padrão canônico <tipo>/<id>.png"})
                continue
            dados = p.read_bytes()
            sha = hashlib.sha256(dados).hexdigest()
            hashes[sha].append(f"{tipo}/{p.stem}")
            info = {"sha256": sha, "bytes": len(dados)}
            try:
                cab = cabecalho(dados)
                info.update({k: cab[k] for k in ("largura", "altura", "colorType",
                             "bitDepth", "transparenciaPossivel")})
                dimensoes[f"{cab['largura']}x{cab['altura']}"] += 1
                if tipo == "minifaces":
                    try:
                        met = metricas_enquadramento(dados)
                        info["metricas"] = met
                        for m in motivos_quarentena(cab, met):
                            e = meta.get((tipo, p.stem), {})
                            rel["quarentena"].append(
                                {"id": p.stem, "motivo": m, "metricas": met,
                                 "ligaId": e.get("ligaId"),
                                 "clubeId": e.get("clubeId"),
                                 "prioridade": e.get("prioridade")})
                    except PngNaoSuportado as e:
                        rel["quarentena"].append({"id": p.stem, "motivo": str(e)})
            except PngInvalido as e:
                invalidos.append({"arquivo": rel_path, "motivo": str(e)})
            presentes[p.stem] = info
            entrada = manifesto.get((tipo, p.stem))
            if entrada is None:
                rel["erros"].append(f"{tipo}/{p.stem}: sem entrada no manifesto")
            elif entrada.get("sha256") != sha:
                rel["erros"].append(f"{tipo}/{p.stem}: hash diverge do manifesto")
            elif entrada.get("rightsTier") != "personal-only":
                rel["erros"].append(
                    f"{tipo}/{p.stem}: rightsTier={entrada.get('rightsTier')!r} "
                    "(asset transportado do jogo atual é personal-only)")
        orfaos = sorted(set(presentes) - set(esperado[tipo]))
        faltantes = sorted(set(esperado[tipo]) - set(presentes),
                           key=lambda i: _rank(meta, tipo, i))
        faltantes_priorizados = [
            {"id": i, "nome": meta.get((tipo, i), {}).get("nome"),
             "ligaId": meta.get((tipo, i), {}).get("ligaId"),
             "clubeId": meta.get((tipo, i), {}).get("clubeId"),
             "overall": meta.get((tipo, i), {}).get("overall"),
             "prioridade": meta.get((tipo, i), {}).get("prioridade"),
             "fonteEsperada": meta.get((tipo, i), {}).get("fonteEsperada")}
            for i in faltantes]
        cobertura_liga, cobertura_clube = _cobertura(meta, tipo, presentes)
        for o in orfaos:
            rel["erros"].append(f"{tipo}/{o}: órfão (ID não esperado)")
        for inv in invalidos:
            rel["erros"].append(f"{inv['arquivo']}: {inv['motivo']}")
        if a.exigir_cobertura_total and faltantes:
            rel["erros"].append(f"{tipo}: {len(faltantes)} faltantes com "
                                "cobertura total exigida")
        rel["tipos"][tipo] = {
            "esperados": len(esperado[tipo]), "presentes": len(presentes),
            "cobertura": (round(len(presentes) / len(esperado[tipo]), 4)
                          if esperado[tipo] else None),
            "orfaos": orfaos, "faltantes": faltantes,
            "faltantesPriorizados": faltantes_priorizados,
            "coberturaPorLiga": cobertura_liga,
            "coberturaPorClube": cobertura_clube,
            "invalidos": invalidos, "dimensoes": dict(dimensoes)}
    for (tipo, id_), e in sorted(manifesto.items()):
        if not (raiz / tipo / f"{id_}.png").exists():
            rel["erros"].append(f"manifesto: {tipo}/{id_} sem arquivo")
    rel["duplicadosPorHash"] = {h: ids for h, ids in hashes.items() if len(ids) > 1}
    for h, ids in rel["duplicadosPorHash"].items():
        rel["erros"].append(f"hash duplicado {h[:12]}…: {ids} "
                            "(mesma imagem para IDs distintos = rosto errado em potencial)")
    rel["manifestoPresente"] = caminho_man.exists()
    if not caminho_man.exists():
        rel["erros"].append("manifesto.json ausente na raiz")

    for tipo in TIPOS:
        t = rel["tipos"][tipo]
        print(f"{tipo}: {t['presentes']}/{t['esperados']} presentes "
              f"({t['cobertura']}), órfãos {len(t['orfaos'])}, "
              f"faltantes {len(t['faltantes'])}, dimensões {t['dimensoes']}")
    print(f"quarentena (enquadramento): {len(rel['quarentena'])}")
    for q in rel["quarentena"]:
        print(f"  QUARENTENA {q['id']}: {q['motivo']}")
    print(f"erros: {len(rel['erros'])}")
    for e in rel["erros"]:
        print(f"  ERRO {e}")
    if a.relatorio:
        Path(a.relatorio).expanduser().write_text(
            json.dumps(rel, ensure_ascii=False, indent=1), encoding="utf-8")
    falhou = bool(rel["erros"]) or (bool(rel["quarentena"])
                                    and not a.permitir_quarentena)
    print("GATE:", "FALHOU" if falhou else "OK")
    sys.exit(1 if falhou else 0)


if __name__ == "__main__":
    main()
