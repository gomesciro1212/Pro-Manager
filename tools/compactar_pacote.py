#!/usr/bin/env python3
"""Compacta o pacote de dados para distribuição, sem perda.

O JSON canônico continua sendo a fonte (diff, teste ponta a ponta e
checksum semântico inalterados). O artefato `.json.gz` é gzip
determinístico (mtime=0, nível 9): descompactar devolve os bytes
exatos do original, provado em test_pacote_dados.py. A camada Android
descompacta (GZIPInputStream) e entrega o mesmo texto JSON ao núcleo;
nenhum formato novo entra no save nem no checksum.
"""
import gzip
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent


def compactar(origem: Path, destino: Path) -> tuple[int, int]:
    bruto = origem.read_bytes()
    destino.write_bytes(gzip.compress(bruto, compresslevel=9, mtime=0))
    return len(bruto), destino.stat().st_size


def main(argv):
    origem = Path(argv[1]) if len(argv) > 1 else RAIZ / "dados/pacote-v1.json"
    destino = Path(argv[2]) if len(argv) > 2 else origem.with_suffix(".json.gz")
    antes, depois = compactar(origem, destino)
    print(f"{origem.name}: {antes} B -> {destino.name}: {depois} B "
          f"({depois / antes * 100:.1f}% do original)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
