package com.personalorganizer.testing

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.RoomDatabase
import com.personalorganizer.AppContainer
import org.junit.rules.ExternalResource

/**
 * Espera um texto que depende de leitura assíncrona (DataStore ou Room respondem em outra thread).
 * `waitForIdle()` não espera por isso: a asserção logo depois dele pode rodar antes de a tela carregar.
 */
fun ComposeTestRule.waitForText(text: String, timeoutMillis: Long = 5_000) {
    waitUntil(timeoutMillis) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
}

/**
 * Espera uma condição que não passa pela semântica, como uma flag marcada por um callback. O teste roda na
 * thread principal do Robolectric: sem o `waitForIdle()`, o que uma thread de fundo posta nela (a volta de uma
 * consulta ao banco, por exemplo) não roda enquanto o `waitUntil` espera, e a condição nunca muda.
 */
fun ComposeTestRule.waitUntilIdle(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
    waitUntil(timeoutMillis) {
        waitForIdle()
        condition()
    }
    waitForIdle()
}

/**
 * Fecha os bancos de um teste de tela só depois que a composição e as ViewModels foram destruídas.
 *
 * Um `db.close()` no corpo do teste (ou em `@After`) roda com os coletores ainda vivos: uma consulta em
 * andamento encontra o banco fechado e a exceção derruba este teste ou um dos seguintes. Use com
 * `@get:Rule(order = 0)`, por fora da regra do Compose (`order = 1`).
 */
class CloseAfterUiRule : ExternalResource() {
    private val closers = mutableListOf<() -> Unit>()

    /** Roda [closer] depois da tela; na ordem inversa do registro. */
    fun onClose(closer: () -> Unit) {
        closers += closer
    }

    fun <T : RoomDatabase> register(db: T): T = db.also { onClose(it::close) }

    fun register(container: AppContainer): AppContainer = container.also { register(it.db) }

    override fun after() {
        closers.asReversed().forEach { it() }
        closers.clear()
    }
}
