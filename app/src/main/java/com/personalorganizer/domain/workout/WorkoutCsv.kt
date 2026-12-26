package com.personalorganizer.domain.workout

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

data class CsvRow(
    val day: LocalDate,
    val workout: String,
    val exercise: String,
    val muscle: String,
    val type: String,
    val setNumber: Int,
    val warmup: Boolean,
    val values: SetValues,
)

private const val CSV_HEADER =
    "data;treino;exercício;grupo;tipo;série;aquecimento;carga (kg);repetições;tempo (s);distância (km)"
private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')

/**
 * Escreve o histórico de treinos em CSV compatível com planilhas em pt-BR (UTF-8 com BOM, separador `;`,
 * vírgula decimal sem milhar e quebras CRLF). Descarrega o buffer sem fechar [out].
 */
fun writeWorkoutCsv(rows: Sequence<CsvRow>, out: OutputStream) {
    val writer = BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8))
    writer.write("\uFEFF")
    writer.write(CSV_HEADER)
    writer.write("\r\n")
    for (row in rows) {
        writer.write(DATE_FORMATTER.format(row.day))
        writer.write(";")
        writer.write(formatTextCell(row.workout))
        writer.write(";")
        writer.write(formatTextCell(row.exercise))
        writer.write(";")
        writer.write(formatTextCell(row.muscle))
        writer.write(";")
        writer.write(formatTextCell(row.type))
        writer.write(";")
        writer.write(row.setNumber.toString())
        writer.write(";")
        writer.write(if (row.warmup) "sim" else "não")
        writer.write(";")
        writer.write(row.values.loadGrams?.let(::formatThousandths).orEmpty())
        writer.write(";")
        writer.write(row.values.reps?.toString().orEmpty())
        writer.write(";")
        writer.write(row.values.seconds?.toString().orEmpty())
        writer.write(";")
        writer.write(row.values.distanceMeters?.let(::formatThousandths).orEmpty())
        writer.write("\r\n")
    }
    writer.flush()
}

private fun formatTextCell(value: String): String {
    val neutralized = if (value.isNotEmpty() && value[0] in FORMULA_PREFIXES) "'$value" else value
    val needsQuotes = neutralized.any { it == ';' || it == '"' || it == '\n' || it == '\r' }
    return if (!needsQuotes) {
        neutralized
    } else {
        "\"${neutralized.replace("\"", "\"\"")}\""
    }
}

private fun formatThousandths(millis: Int): String {
    if (millis == 0) return "0"
    val sign = if (millis < 0) "-" else ""
    val absolute = abs(millis.toLong())
    val whole = absolute / 1_000L
    val fraction = (absolute % 1_000L).toInt()
    if (fraction == 0) return "$sign$whole"
    val decimals = fraction.toString().padStart(3, '0').trimEnd('0')
    return "$sign$whole,$decimals"
}
