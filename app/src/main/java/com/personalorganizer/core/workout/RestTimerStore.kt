package com.personalorganizer.core.workout

import android.util.Log
import com.personalorganizer.data.backup.replaceFile
import java.io.File
import java.io.IOException

private const val TAG = "RestTimerStore"

/** A contagem atual numa linha de arquivo, em `noBackupFilesDir`: não vai para backup nem para outro aparelho. */
class RestTimerStore(dir: File) {
    data class Saved(val run: TimerRun, val alerted: Boolean)

    private val file = File(dir, "rest_timer")

    /** Null se não há contagem gravada ou se o arquivo não se deixa ler. */
    fun read(): Saved? = try {
        if (!file.isFile) null else parse(file.readText())
    } catch (e: IOException) {
        logError("Falha ao ler o timer", e)
        null
    } catch (e: IllegalArgumentException) {
        logError("Timer gravado ilegível", e)
        null
    }

    /** Nunca lança: sem o arquivo o timer segue em memória. */
    fun write(run: TimerRun, alerted: Boolean) {
        val line = listOf(
            run.token,
            run.kind.name,
            run.sessionId,
            run.setId,
            run.totalSeconds,
            run.startedAtElapsed,
            run.endsAtElapsed,
            run.bootCount,
            alerted,
        ).joinToString(";")
        try {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(line)
            replaceFile(tmp, file)
        } catch (e: IOException) {
            logError("Falha ao gravar o timer", e)
        }
    }

    /** O log nunca derruba a contagem: em teste de JVM puro o `Log` não existe e lança. */
    private fun logError(message: String, e: Exception) {
        try {
            Log.e(TAG, message, e)
        } catch (_: RuntimeException) {
            // android.util.Log não está disponível fora do Android/Robolectric.
        }
    }

    fun clear() {
        file.delete()
    }

    private fun parse(line: String): Saved {
        val fields = line.split(";")
        require(fields.size == 9) { "Campos demais ou de menos" }
        val run = TimerRun(
            token = fields[0].toLong(),
            kind = TimerKind.valueOf(fields[1]),
            sessionId = fields[2].toLong(),
            setId = fields[3].toLong(),
            totalSeconds = fields[4].toInt(),
            startedAtElapsed = fields[5].toLong(),
            endsAtElapsed = fields[6].toLong(),
            bootCount = fields[7].toInt(),
        )
        return Saved(run, fields[8].toBoolean())
    }
}
