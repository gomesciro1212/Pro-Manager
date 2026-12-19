"""Leitura de PNG só com stdlib: header IHDR/tRNS/PLTE + decode IDAT.

Suporta color types 0 (cinza), 2 (RGB), 3 (paleta), 4 (cinza+alfa),
6 (RGBA), bit depth 8 e 16 (16 é reduzido ao byte alto), sem entrelaçamento.
Fora disso levanta PngNaoSuportado — o gate manda para quarentena, nunca
aceita no escuro. Sem dependência externa (nada de Pillow).
"""
import struct, zlib

ASSINATURA = b"\x89PNG\r\n\x1a\n"
CANAIS = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}


class PngInvalido(Exception):
    pass


class PngNaoSuportado(Exception):
    pass


def ler_chunks(dados):
    if dados[:8] != ASSINATURA:
        raise PngInvalido("assinatura PNG ausente")
    chunks, i = [], 8
    while i + 8 <= len(dados):
        (tam,) = struct.unpack(">I", dados[i:i + 4])
        tipo = dados[i + 4:i + 8].decode("latin1")
        corpo = dados[i + 8:i + 8 + tam]
        if len(corpo) != tam:
            raise PngInvalido(f"chunk {tipo} truncado")
        crc_lido, = struct.unpack(">I", dados[i + 8 + tam:i + 12 + tam])
        if zlib.crc32(dados[i + 4:i + 8 + tam]) & 0xFFFFFFFF != crc_lido:
            raise PngInvalido(f"CRC inválido no chunk {tipo}")
        chunks.append((tipo, corpo))
        i += 12 + tam
        if tipo == "IEND":
            break
    return chunks


def cabecalho(dados):
    """Metadados sem decodificar pixels: dimensões, tipo de cor, transparência."""
    chunks = ler_chunks(dados)
    ihdr = next((c for t, c in chunks if t == "IHDR"), None)
    if ihdr is None or len(ihdr) != 13:
        raise PngInvalido("IHDR ausente/inválido")
    larg, alt, bit_depth, color_type, comp, filtro, interlace = struct.unpack(
        ">IIBBBBB", ihdr)
    tipos = [t for t, _ in chunks]
    return {"largura": larg, "altura": alt, "bitDepth": bit_depth,
            "colorType": color_type, "interlace": interlace,
            "temTRNS": "tRNS" in tipos, "temPLTE": "PLTE" in tipos,
            "canalAlfa": color_type in (4, 6),
            "transparenciaPossivel": color_type in (4, 6) or "tRNS" in tipos,
            "chunks": tipos}


def _desfiltrar(bruto, larg, alt, bytes_por_pixel, bytes_por_linha):
    linhas, ant, i = [], bytearray(bytes_por_linha), 0
    for _ in range(alt):
        if i >= len(bruto):
            raise PngInvalido("IDAT curto para as dimensões do IHDR")
        f = bruto[i]; i += 1
        linha = bytearray(bruto[i:i + bytes_por_linha]); i += bytes_por_linha
        if len(linha) != bytes_por_linha:
            raise PngInvalido("linha de pixels truncada")
        for x in range(bytes_por_linha):
            a = linha[x - bytes_por_pixel] if x >= bytes_por_pixel else 0
            b = ant[x]
            c = ant[x - bytes_por_pixel] if x >= bytes_por_pixel else 0
            if f == 1:
                linha[x] = (linha[x] + a) & 0xFF
            elif f == 2:
                linha[x] = (linha[x] + b) & 0xFF
            elif f == 3:
                linha[x] = (linha[x] + (a + b) // 2) & 0xFF
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pred = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                linha[x] = (linha[x] + pred) & 0xFF
            elif f != 0:
                raise PngInvalido(f"filtro PNG desconhecido: {f}")
        linhas.append(bytes(linha)); ant = linha
    return linhas


def mapa_alfa(dados):
    """Retorna (largura, altura, linhas de alfa 0-255). Levanta se não suportado."""
    cab = cabecalho(dados)
    larg, alt, bd, ct = (cab["largura"], cab["altura"],
                         cab["bitDepth"], cab["colorType"])
    if cab["interlace"] != 0:
        raise PngNaoSuportado("PNG entrelaçado (Adam7) — converter antes do gate")
    if ct not in CANAIS or bd not in (8, 16) or (ct == 3 and bd != 8):
        raise PngNaoSuportado(f"colorType {ct} / bitDepth {bd} não suportado")
    chunks = ler_chunks(dados)
    idat = b"".join(c for t, c in chunks if t == "IDAT")
    trns = next((c for t, c in chunks if t == "tRNS"), None)
    try:
        bruto = zlib.decompress(idat)
    except zlib.error as e:
        raise PngInvalido(f"IDAT não descomprime: {e}")
    canais = CANAIS[ct]
    passo = canais * (bd // 8)
    linhas = _desfiltrar(bruto, larg, alt, passo, larg * passo)
    alfa = []
    for linha in linhas:
        row = bytearray(larg)
        for x in range(larg):
            px = linha[x * passo:(x + 1) * passo]
            if ct in (4, 6):  # alfa é o último canal
                row[x] = px[-2] if bd == 16 else px[-1]
            elif ct == 3 and trns is not None:
                idx = px[0]
                row[x] = trns[idx] if idx < len(trns) else 255
            elif ct in (0, 2) and trns is not None:
                # tRNS: valor(es) de cor totalmente transparente (16-bit cada)
                vals = struct.unpack(">" + "H" * canais, trns[:2 * canais])
                if bd == 8:
                    vals = tuple(v & 0xFF for v in vals)
                    row[x] = 0 if tuple(px) == vals else 255
                else:
                    atual = struct.unpack(">" + "H" * canais, px)
                    row[x] = 0 if atual == vals else 255
            else:
                row[x] = 255
        alfa.append(bytes(row))
    return larg, alt, alfa


def metricas_enquadramento(dados, limiar_alfa=16):
    """Métricas de massa opaca para a heurística de rosto (ver gate_assets).

    Não identifica pessoa nem prova enquadramento: é triagem. Sinal de
    corpo inteiro = figura estreita ocupando a altura toda até a base,
    com metade inferior esparsa (pernas) em vez de ombros largos.
    """
    larg, alt, alfa = mapa_alfa(dados)
    total = larg * alt
    opacos = metade_inf = faixa_base = 0
    min_x, max_x, min_y, max_y = larg, -1, alt, -1
    colunas_base = set()
    inicio_base = int(alt * 0.9)
    for y, row in enumerate(alfa):
        for x, a in enumerate(row):
            if a > limiar_alfa:
                opacos += 1
                if y >= alt // 2:
                    metade_inf += 1
                if y >= inicio_base:
                    faixa_base += 1; colunas_base.add(x)
                min_x, max_x = min(min_x, x), max(max_x, x)
                min_y, max_y = min(min_y, y), max(max_y, y)
    if opacos == 0:
        return {"opacos": 0, "razaoOpaca": 0.0}
    return {
        "opacos": opacos, "razaoOpaca": round(opacos / total, 4),
        "densidadeMetadeInferior": round(metade_inf / (total / 2), 4),
        "participacaoMetadeInferior": round(metade_inf / opacos, 4),
        "densidadeFaixaBase10": round(faixa_base / (total * 0.1), 4),
        "larguraFaixaBase10": round(len(colunas_base) / larg, 4),
        "bbox": [min_x, min_y, max_x, max_y],
        "bboxLarguraRel": round((max_x - min_x + 1) / larg, 4),
        "bboxAlturaRel": round((max_y - min_y + 1) / alt, 4),
        "bboxBaseRel": round((max_y + 1) / alt, 4),
        "bboxTopoRel": round(min_y / alt, 4),
    }
