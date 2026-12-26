package com.personalorganizer

import android.os.Looper
import kotlinx.coroutines.job
import org.robolectric.Shadows.shadowOf

/**
 * O processo morre: os trabalhos param e o banco fecha antes de um novo `onCreate` abrir o mesmo arquivo. Com os dois
 * abertos, o novo às vezes encontra o banco travado.
 */
internal fun App.killProcess() {
    val old = container
    val jobs = listOf(appScope, old.appScope).flatMap { it.coroutineContext.job.children.toList() }
    jobs.forEach { it.cancel() }
    val deadline = System.currentTimeMillis() + 10_000
    while (!jobs.all { it.isCompleted }) {
        check(System.currentTimeMillis() < deadline) { "O processo antigo não parou" }
        Thread.sleep(10)
        shadowOf(Looper.getMainLooper()).idle()
    }
    old.db.close()
}
