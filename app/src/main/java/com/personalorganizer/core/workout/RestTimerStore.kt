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
        Log.e(TAG, "Falha ao ler o timer", e)
        null
    } catch (e: IllegalArgumentException) {
        Log.e(TAG, "Timer gravado ilegível", e)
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
            run.startedOffScreen,
        ).joinToString(";")
        try {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(line)
            replaceFile(tmp, file)
        } catch (e: IOException) {
            Log.e(TAG, "Falha ao gravar o timer", e)
        }
    }

    fun clear() {
        file.delete()
    }

    private fun parse(line: String): Saved {
        val fields = line.split(";")
        // O décimo campo veio depois: um arquivo de 9 ainda se lê.
        require(fields.size in 9..10) { "Campos demais ou de menos" }
        val run = TimerRun(
            token = fields[0].toLong(),
            kind = TimerKind.valueOf(fields[1]),
            sessionId = fields[2].toLong(),
            setId = fields[3].toLong(),
            totalSeconds = fields[4].toInt(),
            startedAtElapsed = fields[5].toLong(),
            endsAtElapsed = fields[6].toLong(),
            bootCount = fields[7].toInt(),
            startedOffScreen = fields.getOrNull(9).toBoolean(),
        )
        return Saved(run, fields[8].toBoolean())
    }
}
