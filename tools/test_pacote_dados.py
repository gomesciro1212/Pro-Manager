#!/usr/bin/env python3
"""Testes executados do pacote v1 real e do validador (stdlib unittest)."""
import copy
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pacote_dados as pd

PACOTE = json.loads((Path(__file__).resolve().parent.parent /
                     "dados/pacote-v1.json").read_text(encoding="utf-8"))


def mutado(fn):
    pacote = copy.deepcopy(PACOTE)
    fn(pacote)
    pacote["checksumSha256"] = pd.checksum(pacote)
    return pacote


class PacoteRealTest(unittest.TestCase):
    def test_pacote_v1_valido(self):
        self.assertEqual([], pd.validar(PACOTE))

    def test_contagens_esperadas(self):
        esperado = {"premier_league": (20, 499), "championship": (24, 612),
                    "la_liga": (20, 500), "brasileirao": (20, 535),
                    "bundesliga": (18, 462), "serie_a": (20, 510),
                    "ligue_1": (18, 450), "mls": (30, 785),
                    "agentes_livres": (0, 103)}
        contagens = pd.contagens_por_liga(PACOTE)
        for liga, (clubes, jogadores) in esperado.items():
            self.assertEqual(clubes, contagens[liga]["clubes"], liga)
            self.assertEqual(jogadores, contagens[liga]["jogadores"], liga)
        self.assertEqual(170, len(PACOTE["clubs"]))
        self.assertEqual(4456, len(PACOTE["players"]))

    def test_calibracao(self):
        jogadores = PACOTE["players"]
        self.assertEqual(92, max(j["overall"] for j in jogadores))
        self.assertEqual(7, sum(j["overall"] >= 90 for j in jogadores))
        self.assertLessEqual(sum(j["potential"] >= 90 for j in jogadores),
                             pd.POTENCIAL_90_MAIS_MAXIMO)
        self.assertLessEqual(sum(j["potential"] >= 88 for j in jogadores),
                             pd.POTENCIAL_88_MAIS_MAXIMO)
        messi = next(j for j in jogadores if j["id"] == "mls_messi")
        self.assertEqual((87, 87), (messi["overall"], messi["potential"]))

    def test_kanu_unico_e_aposentado(self):
        ids = [j["id"] for j in PACOTE["players"]]
        self.assertIn("bah_kanu", ids)
        self.assertNotIn("bra_bah_kanu", ids)
        self.assertIn("bra_bah_kanu", PACOTE["retiredPlayerIds"])

    def test_checksum_round_trip(self):
        texto = json.dumps(PACOTE, ensure_ascii=False)
        relido = json.loads(texto)
        self.assertEqual(PACOTE["checksumSha256"], pd.checksum(relido))
        self.assertEqual([], pd.validar(relido))


class ValidadorTest(unittest.TestCase):
    def assertInvalido(self, pacote, trecho):
        erros = pd.validar(pacote)
        self.assertTrue(any(trecho in e for e in erros), erros[:5])

    def test_checksum_divergente(self):
        pacote = copy.deepcopy(PACOTE)
        pacote["players"][0]["overall"] += 1
        self.assertInvalido(pacote, "checksum")

    def test_id_duplicado(self):
        self.assertInvalido(mutado(
            lambda p: p["players"].append(copy.deepcopy(p["players"][0]))),
            "duplicado")

    def test_referencia_quebrada(self):
        self.assertInvalido(mutado(
            lambda p: p["players"][0].update(clubId="clube_inexistente")),
            "clube inexistente")

    def test_elenco_fora_sem_excecao(self):
        def quebra(p):
            p["squadExceptions"] = [e for e in p["squadExceptions"]
                                    if e["clubId"] != "everton"]
        self.assertInvalido(mutado(quebra), "sem exceção")

    def test_campo_ausente(self):
        self.assertInvalido(mutado(lambda p: p["players"][0].pop("overall")),
                            "campo ausente")

    def test_calibracao_oitavo_90(self):
        def quebra(p):
            alvo = next(j for j in p["players"] if j["overall"] == 89)
            alvo["overall"] = 90
            alvo["potential"] = max(alvo["potential"], 90)
        self.assertInvalido(mutado(quebra), "jogadores 90+")

    def test_messi_fora_da_meta(self):
        def quebra(p):
            messi = next(j for j in p["players"] if j["id"] == "mls_messi")
            messi["overall"] = 88
            messi["potential"] = 88
        self.assertInvalido(mutado(quebra), "Messi")


if __name__ == "__main__":
    unittest.main(verbosity=2)


class CompactacaoDistribuicaoTest(unittest.TestCase):
    def test_gzip_round_trip_bytes_identicos(self):
        import gzip
        import tempfile
        import compactar_pacote as cp
        origem = (Path(__file__).resolve().parent.parent /
                  "dados/pacote-v1.json")
        bruto = origem.read_bytes()
        with tempfile.TemporaryDirectory() as tmp:
            destino = Path(tmp) / "pacote-v1.json.gz"
            antes, depois = cp.compactar(origem, destino)
            self.assertEqual(len(bruto), antes)
            self.assertLess(depois, antes // 10)
            relido = gzip.decompress(destino.read_bytes())
        self.assertEqual(bruto, relido)
        pacote = json.loads(relido)
        self.assertEqual(PACOTE["checksumSha256"], pd.checksum(pacote))
        self.assertEqual([], pd.validar(pacote))

    def test_gzip_deterministico(self):
        import gzip
        bruto = (Path(__file__).resolve().parent.parent /
                 "dados/pacote-v1.json").read_bytes()
        self.assertEqual(gzip.compress(bruto, 9, mtime=0),
                         gzip.compress(bruto, 9, mtime=0))
