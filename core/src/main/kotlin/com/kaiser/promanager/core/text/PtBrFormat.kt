package com.kaiser.promanager.core.text

import com.kaiser.promanager.core.competition.GameDate
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Formatação única de texto voltado ao usuário, em PT-BR e sem depender
 * de locale da plataforma: milhar com ponto, decimal com vírgula, moeda
 * "€ 1.234.567", milhões "€ 12,3 mi" e data "31/12/2026".
 *
 * Termos únicos do jogo (auditoria de textos): elenco, folha salarial,
 * orçamento, olheiro, base sub-20, comissão técnica, livro-caixa.
 * "Overall", "preset" e "playoff" são termos do jogo usados pelo
 * próprio Kaiser e ficam como estão.
 */
object PtBrFormat {

    /** Inteiro com separador de milhar: 1234567 -> "1.234.567". */
    fun integer(value: Long): String {
        val negative = value < 0L
        val digits = (if (negative) -value else value).toString()
        val grouped = StringBuilder()
        for ((index, char) in digits.withIndex()) {
            if (index > 0 && (digits.length - index) % 3 == 0) grouped.append('.')
            grouped.append(char)
        }
        return (if (negative) "-" else "") + grouped.toString()
    }

    /** Euros inteiros: 12500000 -> "€ 12.500.000"; negativo -> "-€ 900.000". */
    fun eur(amountEur: Long): String =
        if (amountEur < 0L) "-€ " + integer(-amountEur) else "€ " + integer(amountEur)

    /** Euros em milhões com uma casa: 12300000.0 -> "€ 12,3 mi". */
    fun eurMillions(amountEur: Double): String =
        "€ " + decimal1(amountEur / 1_000_000.0) + " mi"

    /** Uma casa decimal com vírgula: 12.34 -> "12,3"; -0.04 -> "0,0". */
    fun decimal1(value: Double): String {
        val rounded = (value * 10.0).roundToLong()
        if (rounded == 0L) return "0,0"
        val sign = if (rounded < 0L) "-" else ""
        return sign + (abs(rounded) / 10).toString() + "," + (abs(rounded) % 10).toString()
    }

    /** Duas casas decimais com vírgula: 2.654 -> "2,65"; inteiro vira "3". */
    fun decimal2(value: Double): String {
        val scaled = (value * 100.0).roundToLong()
        if (scaled % 100L == 0L) return integer(scaled / 100L)
        val sign = if (scaled < 0L) "-" else ""
        val fraction = (abs(scaled) % 100L).toString().padStart(2, '0')
        return sign + integer(abs(scaled) / 100L) + "," + fraction
    }

    /** Percentual a partir de permilagem: 654 -> "65,4%". */
    fun percentPermille(permille: Int): String =
        decimal1(permille / 10.0) + "%"

    /** Data do jogo em PT-BR: 2026-12-31 -> "31/12/2026". */
    fun date(date: GameDate): String =
        date.day.toString().padStart(2, '0') + "/" +
            date.month.toString().padStart(2, '0') + "/" +
            date.year.toString().padStart(4, '0')

    /** "1 temporada" / "3 temporadas", sem "(s)". */
    fun plural(count: Int, singular: String, plural: String): String =
        "$count " + if (count == 1 || count == -1) singular else plural
}
