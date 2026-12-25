package com.personalorganizer.domain.workout

import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.time.LocalDate
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkoutCsvTest {
    private val day = LocalDate.of(2026, 12, 24)

    private fun row(
        day: LocalDate = this.day,
        workout: String = "Treino A",
        exercise: String = "Supino",
        muscle: String = "Peito",
        type: String = "Carga e repetições",
        setNumber: Int = 1,
        warmup: Boolean = false,
        values: SetValues = SetValues(loadGrams = 40_000, reps = 10),
    ) = CsvRow(day, workout, exercise, muscle, type, setNumber, warmup, values)

    private fun renderBytes(vararg rows: CsvRow): ByteArray {
        val out = ByteArrayOutputStream()
        writeWorkoutCsv(rows.asSequence(), out)
        return out.toByteArray()
    }

    private fun renderText(vararg rows: CsvRow): String =
        renderBytes(*rows).toString(Charsets.UTF_8).removePrefix("\uFEFF")

    @Test
    fun csv_startsWithBomAndHeader() {
        val bytes = renderBytes()

        assertEquals(listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.take(3))
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        assertEquals(
            "data;treino;exercício;grupo;tipo;série;aquecimento;carga (kg);repetições;tempo (s);distância (km)\r\n",
            text,
        )
    }

    @Test
    fun csv_decimalComma_noThousands() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            val text = renderText(
                row(values = SetValues(loadGrams = 1_250, reps = 10)),
                row(values = SetValues(loadGrams = 1_000_000, reps = 1)),
                row(values = SetValues(seconds = 1800, distanceMeters = 3_200)),
                row(values = SetValues(seconds = 3600, distanceMeters = 1_000_000)),
            )

            val lines = text.split("\r\n").drop(1).filter { it.isNotEmpty() }
            assertEquals(
                listOf(
                    "24/12/2026;Treino A;Supino;Peito;Carga e repetições;1;não;1,25;10;;",
                    "24/12/2026;Treino A;Supino;Peito;Carga e repetições;1;não;1000;1;;",
                    "24/12/2026;Treino A;Supino;Peito;Carga e repetições;1;não;;;1800;3,2",
                    "24/12/2026;Treino A;Supino;Peito;Carga e repetições;1;não;;;3600;1000",
                ),
                lines,
            )
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun csv_escapesSeparatorQuotesAndNewline() {
        val text = renderText(
            row(
                workout = "Treino; A",
                exercise = "Supino \"Reto\"",
                muscle = "Peito\nSuperior",
                type = "Linha\r\nDupla",
            ),
        )

        val dataLine = text.removePrefix(
            "data;treino;exercício;grupo;tipo;série;aquecimento;carga (kg);repetições;tempo (s);distância (km)\r\n",
        )
        assertEquals(
            "24/12/2026;\"Treino; A\";\"Supino \"\"Reto\"\"\";\"Peito\nSuperior\";\"Linha\r\nDupla\";1;não;40;10;;\r\n",
            dataLine,
        )
    }

    @Test
    fun csv_formulaLikeName_isNeutralized() {
        val text = renderText(
            row(workout = "=1+1", exercise = "+1", muscle = "-Peito", type = "@SUM"),
            row(workout = "\t=CMD()", exercise = "\r=1+1", muscle = "=A;B", type = "Normal"),
        )

        val lines = text.split("\r\n").drop(1).filter { it.isNotEmpty() }
        assertEquals(
            listOf(
                "24/12/2026;'=1+1;'+1;'-Peito;'@SUM;1;não;40;10;;",
                "24/12/2026;'\t=CMD();\"'\r=1+1\";\"'=A;B\";Normal;1;não;40;10;;",
            ),
            lines,
        )
    }

    @Test
    fun csv_missingValuesAreEmpty() {
        val text = renderText(
            row(warmup = true, values = SetValues()),
        )

        val lines = text.split("\r\n").drop(1).filter { it.isNotEmpty() }
        assertEquals(
            listOf("24/12/2026;Treino A;Supino;Peito;Carga e repetições;1;sim;;;;"),
            lines,
        )
    }

    @Test
    fun csv_zeroLoad_isZeroNotEmpty() {
        val text = renderText(
            row(type = "Peso do corpo", values = SetValues(loadGrams = 0, reps = 12)),
        )

        val lines = text.split("\r\n").drop(1).filter { it.isNotEmpty() }
        assertEquals(
            listOf("24/12/2026;Treino A;Supino;Peito;Peso do corpo;1;não;0;12;;"),
            lines,
        )
    }

    @Test
    fun csv_flushesWithoutClosingStream() {
        val backing = ByteArrayOutputStream()
        var flushed = false
        var closed = false
        val tracked = object : FilterOutputStream(backing) {
            override fun write(b: ByteArray, off: Int, len: Int) {
                out.write(b, off, len)
            }

            override fun flush() {
                flushed = true
                super.flush()
            }

            override fun close() {
                closed = true
                super.close()
            }
        }

        writeWorkoutCsv(sequenceOf(row()), tracked)

        assertTrue(flushed)
        assertFalse(closed)
        assertTrue(backing.toString(Charsets.UTF_8).contains("Treino A"))
    }
}
