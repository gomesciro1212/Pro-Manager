#!/usr/bin/env python3
"""Transporte auditável de assets do Pro Manager ATUAL para o remaster.

Copia de uma árvore fonte (checkout do jogo atual) para o destino canônico
<destino>/<tipo>/<id>.png e gera/atualiza <destino>/manifesto.json com
SHA-256, origem relativa, tamanho e rightsTier=personal-only por arquivo.
Nunca usa alias: arquivo cujo nome não é exatamente um ID esperado só
entra com mapeamento explícito e revisado (--mapa), e o mapeamento fica
registrado no manifesto. Recusa sobrescrever arquivo divergente sem
--sobrescrever-divergente; arquivo idêntico é ignorado (idempotente).

Fontes declaradas, sempre checkout completo do Pro Manager ATUAL e em
transportes separados, um por fonte (--fonte-declarada):
  main  minifaces app/src/main/assets/minifaces/<playerId>.png
        escudos   app/src/main/assets/logos/clubs/<liga>/2026-27/<nome>.png
                  (nome nem sempre é o clubId, ex.: bayern.png)
  pr6   branch minifaces-brasileirao (488 do Brasileirão; 13 sem retrato
        seguro continuam faltantes, nunca substituídos por outro rosto)
  pr7   branch calendario-brasileirao-estaduais (27 escudos de Estadual;
        Cametá sem escudo continua faltante)
Fonte do Pro Soccer é recusada (caminho ou rótulo). Miniface resolve só
por ID exato: --mapa é proibido para minifaces. Para escudos, --mapa só
com --mapa-revisado (stem da origem -> clubId, conferido à mão) e fica
registrado no manifesto.

Uso:
  python3 transportar_assets.py --fonte ~/checkout-main/.../minifaces \
      --destino ./assets-transportados --tipo minifaces \
      --manifesto-esperado manifesto-esperado-v1.json \
      --fonte-declarada main \
      --rotulo-fonte "Pro-Manager-27- main <commit>" [--dry-run]
"""
import argparse, hashlib, json, shutil, sys
from datetime import date
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from manifesto_esperado import carregar_esperados, formato_de

FONTES = ("main", "pr6", "pr7")


def ids_esperados(a, tipo):
    formato, caminho = formato_de(a)
    try:
        ids, meta = carregar_esperados(caminho, formato)
    except (ValueError, KeyError, json.JSONDecodeError) as e:
        sys.exit(f"esperados inválidos ({caminho}): {e}")
    return set(ids[tipo]), meta


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--fonte", required=True, help="árvore fonte (somente leitura)")
    ap.add_argument("--destino", required=True, help="raiz canônica de destino")
    ap.add_argument("--tipo", required=True, choices=("minifaces", "escudos"))
    ap.add_argument("--manifesto-esperado")
    ap.add_argument("--pacote")
    ap.add_argument("--base")
    ap.add_argument("--esperados")
    ap.add_argument("--mapa", help="escudos: JSON {stemOrigem: clubId} revisado")
    ap.add_argument("--mapa-revisado", action="store_true",
                    help="declara que o mapa de escudos foi conferido à mão")
    ap.add_argument("--fonte-declarada", required=True, choices=FONTES,
                    help="main, pr6 (minifaces Brasileirão) ou pr7 (Estaduais)")
    ap.add_argument("--rotulo-fonte", required=True,
                    help="procedência registrada no manifesto (repo/branch/commit)")
    ap.add_argument("--sobrescrever-divergente", action="store_true")
    ap.add_argument("--dry-run", action="store_true")
    a = ap.parse_args()
    if not formato_de(a)[0]:
        ap.error("informe --manifesto-esperado, --pacote, --base ou --esperados")
    fonte, destino = Path(a.fonte).expanduser(), Path(a.destino).expanduser()
    if not fonte.is_dir():
        sys.exit(f"fonte não é diretório: {fonte}")
    partes = {parte.lower().replace("_", "-") for parte in fonte.parts}
    if "pro-soccer" in partes or "pro soccer" in a.rotulo_fonte.lower() \
            or "pro-soccer" in a.rotulo_fonte.lower():
        sys.exit("fonte recusada: assets só do Pro Manager atual, nunca do Pro Soccer")
    if a.mapa and a.tipo == "minifaces":
        sys.exit("mapa proibido para minifaces: resolução só por ID exato, sem alias")
    if a.mapa and not a.mapa_revisado:
        sys.exit("mapa de escudos exige --mapa-revisado (conferido à mão)")
    esperado, meta = ids_esperados(a, a.tipo)
    mapa = json.loads(Path(a.mapa).expanduser().read_text(encoding="utf-8")) \
        if a.mapa else {}
    for stem, id_ in mapa.items():
        if id_ not in esperado:
            sys.exit(f"mapa: {stem} -> {id_} não é ID esperado; corrija o mapa")

    pasta_destino = destino / a.tipo
    caminho_man = destino / "manifesto.json"
    manifesto = {"schema": "pro-manager-remaster/assets-manifesto-v1", "assets": []}
    if caminho_man.exists():
        manifesto = json.loads(caminho_man.read_text(encoding="utf-8"))
    entradas = {(e["tipo"], e["id"]): e for e in manifesto.get("assets", [])}

    copiados = identicos = 0
    recusados, ignorados, conflitos = [], [], []
    vistos = {}
    for p in sorted(fonte.rglob("*.png")):
        id_ = p.stem if p.stem in esperado else mapa.get(p.stem)
        origem_rel = str(p.relative_to(fonte))
        if id_ is None:
            ignorados.append(origem_rel)  # órfão na fonte: reportado, nunca adivinhado
            continue
        if id_ in vistos:
            conflitos.append({"id": id_, "origens": [vistos[id_], origem_rel]})
            continue
        vistos[id_] = origem_rel
        dados = p.read_bytes()
        sha = hashlib.sha256(dados).hexdigest()
        alvo = pasta_destino / f"{id_}.png"
        if alvo.exists():
            sha_atual = hashlib.sha256(alvo.read_bytes()).hexdigest()
            if sha_atual == sha:
                identicos += 1
            elif not a.sobrescrever_divergente:
                recusados.append({"id": id_, "origem": origem_rel,
                                  "motivo": "destino divergente; use "
                                            "--sobrescrever-divergente após revisar"})
                continue
        if not a.dry_run:
            pasta_destino.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(p, alvo)
        entradas[(a.tipo, id_)] = {
            "tipo": a.tipo, "id": id_, "arquivo": f"{a.tipo}/{id_}.png",
            "sha256": sha, "bytes": len(dados), "origem": origem_rel,
            "mapeado": p.stem != id_, "fonte": a.rotulo_fonte,
            "fonteDeclarada": a.fonte_declarada,
            "ligaId": meta.get((a.tipo, id_), {}).get("ligaId"),
            "clubeId": meta.get((a.tipo, id_), {}).get("clubeId"),
            "rightsTier": "personal-only", "transportadoEm": date.today().isoformat()}
        copiados += 1

    presentes = {id_ for (tipo, id_) in entradas if tipo == a.tipo}
    faltantes = sorted(esperado - presentes,
                       key=lambda i: ((meta.get((a.tipo, i), {})
                                       .get("prioridade") or {}).get("tier", 99),
                                      (meta.get((a.tipo, i), {})
                                       .get("prioridade") or {})
                                      .get("rankGlobal", 10 ** 9), i))
    if not a.dry_run:
        destino.mkdir(parents=True, exist_ok=True)
        manifesto["assets"] = [entradas[k] for k in sorted(entradas)]
        fontes = manifesto.setdefault("fontesDeclaradas", [])
        registro = {"fonteDeclarada": a.fonte_declarada, "rotulo": a.rotulo_fonte,
                    "tipo": a.tipo, "transportadoEm": date.today().isoformat()}
        if registro not in fontes:
            fontes.append(registro)
        manifesto["rightsTier"] = "personal-only"
        caminho_man.write_text(json.dumps(manifesto, ensure_ascii=False, indent=1),
                               encoding="utf-8")
    print(json.dumps({"tipo": a.tipo, "fonteDeclarada": a.fonte_declarada,
                      "copiados": copiados, "identicos": identicos,
                      "recusados": recusados, "conflitos": conflitos,
                      "orfaosNaFonte": ignorados,
                      "ignoradosSemIdEsperado": ignorados,
                      "faltantesAposEstaFonte": faltantes,
                      "dryRun": a.dry_run}, ensure_ascii=False, indent=1))
    if recusados or conflitos:
        sys.exit(1)


if __name__ == "__main__":
    main()
