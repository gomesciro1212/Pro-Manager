#!/usr/bin/env python3
"""Teste do gate/transporte com fixtures sintéticas mínimas (stdlib).

Gera PNGs RGBA pequenos em diretório temporário: rosto-like (cabeça +
ombros largos), corpo-inteiro-like (figura estreita até a base), fundo
opaco, duplicado por hash, órfão, faltante, nome inválido e manifesto
divergente; roda transporte + gate como subprocessos e confere exit codes
e relatório. Não usa asset real nenhum.

  python3 test_gate.py
"""
import json, struct, subprocess, sys, tempfile, zlib
from pathlib import Path

AQUI = Path(__file__).resolve().parent


def chunk(tipo, corpo):
    return (struct.pack(">I", len(corpo)) + tipo + corpo
            + struct.pack(">I", zlib.crc32(tipo + corpo) & 0xFFFFFFFF))


def png_rgba(larg, alt, opaco):
    """opaco(x, y) -> bool. Cor fixa; alfa 255 onde opaco, 0 onde não."""
    linhas = b""
    for y in range(alt):
        linha = bytearray([0])
        for x in range(larg):
            linha += bytes((200, 160, 120, 255 if opaco(x, y) else 0))
        linhas += bytes(linha)
    ihdr = struct.pack(">IIBBBBB", larg, alt, 8, 6, 0, 0, 0)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr)
            + chunk(b"IDAT", zlib.compress(linhas)) + chunk(b"IEND", b""))


def rosto(x, y):  # cabeça elíptica em cima + ombros largos embaixo
    cabeca = ((x - 32) / 18) ** 2 + ((y - 22) / 20) ** 2 <= 1
    ombros = y >= 46 and 6 <= x <= 57
    return cabeca or ombros


def corpo(x, y):  # cabeça pequena, tronco e pernas estreitas até a base
    cabeca = ((x - 32) / 7) ** 2 + ((y - 8) / 8) ** 2 <= 1
    tronco = 26 <= x <= 37 and 16 <= y <= 36
    pernas = (27 <= x <= 30 or 33 <= x <= 36) and 37 <= y <= 63
    return cabeca or tronco or pernas


def rodar(*args):
    r = subprocess.run([sys.executable, *args], capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def main():
    falhas = []

    def conferir(nome, cond, detalhe=""):
        print(("OK   " if cond else "FALHA"), nome, detalhe if not cond else "")
        if not cond:
            falhas.append(nome)

    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        fonte = tmp / "fonte"; fonte.mkdir()
        (fonte / "jog_rosto.png").write_bytes(png_rgba(64, 64, rosto))
        (fonte / "jog_corpo.png").write_bytes(png_rgba(64, 64, corpo))
        (fonte / "jog_opaco.png").write_bytes(png_rgba(64, 64, lambda x, y: True))
        (fonte / "jog_copia.png").write_bytes(png_rgba(64, 64, rosto))  # hash dup
        (fonte / "desconhecido.png").write_bytes(png_rgba(64, 64, rosto))
        esperados = tmp / "ids.json"
        esperados.write_text(json.dumps(
            {"minifaces": ["jog_rosto", "jog_corpo", "jog_opaco", "jog_copia",
                           "jog_faltante"], "escudos": []}))
        destino = tmp / "destino"

        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte", str(fonte),
                        "--destino", str(destino), "--tipo", "minifaces",
                        "--esperados", str(esperados),
                        "--fonte-declarada", "main",
                        "--rotulo-fonte", "fixture sintética de teste")
        conferir("transporte copia 4 e ignora órfão da fonte",
                 rc == 0 and '"copiados": 4' in out
                 and "desconhecido.png" in out, out)
        man = json.loads((destino / "manifesto.json").read_text())
        conferir("manifesto com sha256/origem/rightsTier personal-only",
                 len(man["assets"]) == 4 and all(
                     len(e["sha256"]) == 64 and e["origem"]
                     and e["rightsTier"] == "personal-only"
                     for e in man["assets"]))

        rel = tmp / "gate.json"
        rc, out = rodar(str(AQUI / "gate_assets.py"), "--raiz", str(destino),
                        "--esperados", str(esperados), "--relatorio", str(rel))
        r = json.loads(rel.read_text())
        q = {x["id"] for x in r["quarentena"]}
        conferir("gate falha (quarentena + hash duplicado)", rc == 1, out)
        conferir("corpo inteiro em quarentena", "jog_corpo" in q, str(q))
        conferir("fundo opaco em quarentena", "jog_opaco" in q, str(q))
        conferir("rosto-like fora da quarentena", "jog_rosto" not in q, str(q))
        conferir("duplicado por hash detectado",
                 len(r["duplicadosPorHash"]) == 1, str(r["duplicadosPorHash"]))
        conferir("faltante reportado sem virar erro",
                 r["tipos"]["minifaces"]["faltantes"] == ["jog_faltante"]
                 and not any("jog_faltante" in e for e in r["erros"]))

        # árvore limpa: só o rosto, cobertura total -> gate OK
        limpo = tmp / "limpo"; (limpo / "minifaces").mkdir(parents=True)
        (limpo / "minifaces" / "jog_rosto.png").write_bytes(png_rgba(64, 64, rosto))
        (limpo / "minifaces" / "Nome Errado.png").write_bytes(png_rgba(8, 8, rosto))
        ids_limpo = tmp / "ids_limpo.json"
        ids_limpo.write_text(json.dumps({"minifaces": ["jog_rosto"], "escudos": []}))
        rc, out = rodar(str(AQUI / "gate_assets.py"), "--raiz", str(limpo),
                        "--esperados", str(ids_limpo))
        conferir("nome fora do padrão + sem manifesto falha o gate",
                 rc == 1 and "Nome Errado" in out and "manifesto" in out, out)
        (limpo / "minifaces" / "Nome Errado.png").unlink()
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte", str(fonte),
                        "--destino", str(limpo), "--tipo", "minifaces",
                        "--esperados", str(ids_limpo),
                        "--fonte-declarada", "main",
                        "--rotulo-fonte", "fixture sintética de teste")
        conferir("transporte idempotente p/ idêntico, ignora resto",
                 rc == 0 and '"identicos": 1' in out, out)
        rc, out = rodar(str(AQUI / "gate_assets.py"), "--raiz", str(limpo),
                        "--esperados", str(ids_limpo),
                        "--exigir-cobertura-total")
        conferir("gate OK em árvore limpa com cobertura total",
                 rc == 0 and "GATE: OK" in out, out)

        # divergência: altera destino e tenta transportar sem flag
        (limpo / "minifaces" / "jog_rosto.png").write_bytes(png_rgba(64, 64, corpo))
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte", str(fonte),
                        "--destino", str(limpo), "--tipo", "minifaces",
                        "--esperados", str(ids_limpo),
                        "--fonte-declarada", "main",
                        "--rotulo-fonte", "fixture sintética de teste")
        conferir("recusa sobrescrever divergente sem flag",
                 rc == 1 and "recusados" in out, out)
        rc, out = rodar(str(AQUI / "gate_assets.py"), "--raiz", str(limpo),
                        "--esperados", str(ids_limpo))
        conferir("hash divergente do manifesto falha o gate",
                 rc == 1 and "hash diverge" in out, out)

        # --- manifesto esperado + fontes declaradas separadas ---
        pacote = {
            "packageId": "fixture", "contentVersion": 1, "season": "2026/27",
            "checksumSha256": "0" * 64,
            "leagues": [{"id": "liga_a", "name": "Liga A"},
                        {"id": "brasileirao", "name": "Brasileirão"}],
            "clubs": [{"id": "clube_a", "name": "Clube A", "leagueId": "liga_a",
                       "reputation": 80},
                      {"id": "clube_b", "name": "Clube B",
                       "leagueId": "brasileirao", "reputation": 70}],
            "players": (
                [{"id": f"a_{pos.lower()}{n}", "name": f"A {pos}{n}",
                  "clubId": "clube_a", "overall": 90 - n,
                  "primaryPosition": pos}
                 for n, pos in enumerate(
                     ["GK", "RB", "CB", "CB", "LB", "DM", "CM", "AM",
                      "RW", "ST", "LW", "ST"])]
                + [{"id": "b_estrela", "name": "B Estrela", "clubId": "clube_b",
                    "overall": 88, "primaryPosition": "ST"},
                   {"id": "livre_1", "name": "Livre", "clubId": None,
                    "overall": 75, "primaryPosition": "CM"}])}
        arq_pacote = tmp / "pacote.json"
        arq_pacote.write_text(json.dumps(pacote))
        arq_est = tmp / "estaduais.json"
        arq_est.write_text(json.dumps(
            [{"id": "clube_estadual", "nome": "Estadual FC",
              "estadual": "Estadual X"}]))
        arq_man = tmp / "manifesto-esperado.json"
        rc, out = rodar(str(AQUI / "manifesto_esperado.py"), "--pacote",
                        str(arq_pacote), "--saida", str(arq_man),
                        "--estaduais", str(arq_est))
        man_esp = json.loads(arq_man.read_text()) if arq_man.exists() else {}
        conferir("manifesto esperado: escudos 2+1 estadual, minifaces 14",
                 rc == 0 and man_esp["resumo"]["escudosEsperados"] == 3
                 and man_esp["resumo"]["escudosEstadualPendentesDeDeclaracao"] == 27
                 and man_esp["resumo"]["minifacesEsperadas"] == 14
                 and man_esp["coberturaReal"].startswith("desconhecida"), out)
        tiers = {e["id"]: e["prioridade"]["tier"]
                 for e in man_esp["entradas"] if e["tipo"] == "minifaces"}
        conferir("prioridade: XI proxy tier 1, reserva tier 2, livre tier 4",
                 tiers.get("a_st9") == 1 and tiers.get("a_st11") == 2
                 and tiers.get("livre_1") == 4, str(tiers))

        fonte_main = tmp / "checkout-main"; fonte_main.mkdir()
        (fonte_main / "a_st9.png").write_bytes(png_rgba(64, 64, rosto))
        (fonte_main / "orfa.png").write_bytes(png_rgba(64, 64, rosto))
        fonte_pr6 = tmp / "checkout-pr6"; fonte_pr6.mkdir()
        (fonte_pr6 / "b_estrela.png").write_bytes(png_rgba(64, 64, rosto))
        destino2 = tmp / "destino2"
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte",
                        str(fonte_main), "--destino", str(destino2),
                        "--tipo", "minifaces", "--manifesto-esperado",
                        str(arq_man), "--fonte-declarada", "main",
                        "--rotulo-fonte", "fixture main abc")
        conferir("transporte main: órfão reportado, faltante priorizado",
                 rc == 0 and '"orfaosNaFonte"' in out and "orfa.png" in out
                 and '"faltantesAposEstaFonte"' in out, out)
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte",
                        str(fonte_pr6), "--destino", str(destino2),
                        "--tipo", "minifaces", "--manifesto-esperado",
                        str(arq_man), "--fonte-declarada", "pr6",
                        "--rotulo-fonte", "fixture pr6 def")
        man2 = json.loads((destino2 / "manifesto.json").read_text())
        conferir("fontes separadas registradas com hash e rightsTier",
                 rc == 0 and len(man2["assets"]) == 2
                 and {e["fonteDeclarada"] for e in man2["assets"]} == {"main", "pr6"}
                 and man2["rightsTier"] == "personal-only"
                 and len(man2["fontesDeclaradas"]) == 2, out)
        rel2 = tmp / "gate2.json"
        rc, out = rodar(str(AQUI / "gate_assets.py"), "--raiz", str(destino2),
                        "--manifesto-esperado", str(arq_man),
                        "--relatorio", str(rel2))
        r2 = json.loads(rel2.read_text())
        cov = r2["tipos"]["minifaces"]["coberturaPorLiga"]
        falt = r2["tipos"]["minifaces"]["faltantesPriorizados"]
        conferir("gate: cobertura por liga/clube e faltante tier 1 primeiro",
                 cov["liga_a"]["presentes"] == 1
                 and cov["brasileirao"]["presentes"] == 1
                 and r2["tipos"]["minifaces"]["coberturaPorClube"]
                     ["clube_a"]["esperados"] == 12
                 and falt and falt[0]["prioridade"]["tier"] == 1, str(cov))

        fonte_ps = tmp / "Pro-Soccer"; fonte_ps.mkdir()
        (fonte_ps / "a_st9.png").write_bytes(png_rgba(64, 64, rosto))
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte",
                        str(fonte_ps), "--destino", str(destino2),
                        "--tipo", "minifaces", "--manifesto-esperado",
                        str(arq_man), "--fonte-declarada", "main",
                        "--rotulo-fonte", "fixture")
        conferir("fonte Pro Soccer recusada", rc != 0 and "recusada" in out, out)
        mapa = tmp / "mapa.json"
        mapa.write_text(json.dumps({"apelido": "a_st9"}))
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte",
                        str(fonte_main), "--destino", str(destino2),
                        "--tipo", "minifaces", "--manifesto-esperado",
                        str(arq_man), "--mapa", str(mapa),
                        "--fonte-declarada", "main", "--rotulo-fonte", "fixture")
        conferir("mapa/alias proibido em miniface",
                 rc != 0 and "ID exato" in out, out)
        mapa_esc = tmp / "mapa-escudos.json"
        mapa_esc.write_text(json.dumps({"escudo_a": "clube_a"}))
        fonte_esc = tmp / "escudos-fonte"; fonte_esc.mkdir()
        (fonte_esc / "escudo_a.png").write_bytes(png_rgba(64, 64, rosto))
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte",
                        str(fonte_esc), "--destino", str(destino2),
                        "--tipo", "escudos", "--manifesto-esperado",
                        str(arq_man), "--mapa", str(mapa_esc),
                        "--fonte-declarada", "main", "--rotulo-fonte", "fixture")
        conferir("mapa de escudo sem declaração de revisão recusado",
                 rc != 0 and "mapa-revisado" in out, out)
        rc, out = rodar(str(AQUI / "transportar_assets.py"), "--fonte",
                        str(fonte_esc), "--destino", str(destino2),
                        "--tipo", "escudos", "--manifesto-esperado",
                        str(arq_man), "--mapa", str(mapa_esc), "--mapa-revisado",
                        "--fonte-declarada", "main", "--rotulo-fonte", "fixture")
        conferir("mapa de escudo revisado transporta p/ ID canônico",
                 rc == 0 and (destino2 / "escudos" / "clube_a.png").exists(), out)


    print(f"\n{len(falhas)} falha(s)" if falhas else "\ntodos os testes passaram")
    sys.exit(1 if falhas else 0)


if __name__ == "__main__":
    main()
