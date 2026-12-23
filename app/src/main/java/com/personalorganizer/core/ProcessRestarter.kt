package com.personalorganizer.core

import android.app.Activity
import android.content.Intent

/** Reabre o app do zero (processo novo), para Room e DataStore relerem os arquivos. */
object ProcessRestarter {
    fun restart(activity: Activity) {
        val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return
        val component = launch.component ?: return
        activity.startActivity(Intent.makeRestartActivityTask(component))
        activity.finishAffinity()
        Runtime.getRuntime().exit(0)
    }
}
