package com.personalorganizer.core

import android.content.Context
import android.content.Intent

/**
 * Reabre o app do zero (processo novo), para Room e DataStore relerem os arquivos.
 *
 * Usa só o contexto da aplicação: não depende de a Activity que pediu ainda existir (rotação, saída da tela).
 * Aceita qualquer [Context] (uma Activity serve), mas sempre inicia pelo contexto da aplicação.
 */
object ProcessRestarter {
    fun restart(context: Context) {
        val app = context.applicationContext
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        val component = launch.component ?: return
        val intent = Intent.makeRestartActivityTask(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(intent)
        Runtime.getRuntime().exit(0)
    }
}
