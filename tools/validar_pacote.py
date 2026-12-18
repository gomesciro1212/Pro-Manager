#!/usr/bin/env python3
"""Valida um pacote de dados versionado; sai 1 listando toda violação."""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pacote_dados as pd


def main(argv):
    caminho = Path(argv[1]) if len(argv) > 1 else \
        Path(__file__).resolve().parent.parent / "dados/pacote-v1.json"
    pacote = json.loads(caminho.read_text(encoding="utf-8"))
    erros = pd.validar(pacote)
    if erros:
        print(f"INVÁLIDO ({len(erros)} violações):")
        for erro in erros:
            print("-", erro)
        return 1
    contagens = pd.contagens_por_liga(pacote)
    print(f"VÁLIDO: {len(pacote['clubs'])} clubes, {len(pacote['players'])} "
          f"jogadores, conteúdo v{pacote['contentVersion']}, "
          f"checksum {pacote['checksumSha256'][:16]}…")
    for liga, c in contagens.items():
        print(f"  {liga}: {c['clubes']} clubes, {c['jogadores']} jogadores, "
              f"90+={c['overall90']}, pot88+={c['potencial88']}, "
              f"pot90+={c['potencial90']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
