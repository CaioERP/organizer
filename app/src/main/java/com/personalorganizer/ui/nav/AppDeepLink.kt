package com.personalorganizer.ui.nav

import android.content.Context
import android.content.Intent
import com.personalorganizer.MainActivity
import java.time.LocalDate

sealed interface AppDeepLink {
    data class CheckIn(val epochDay: Long) : AppDeepLink

    companion object {
        const val EXTRA_TYPE = "deeplink_type"
        const val EXTRA_EPOCH_DAY = "deeplink_epoch_day"
        const val TYPE_CHECKIN = "checkin"

        fun fromIntent(intent: Intent?): AppDeepLink? {
            if (intent == null) return null
            return when (intent.getStringExtra(EXTRA_TYPE)) {
                TYPE_CHECKIN -> {
                    val epoch = intent.getLongExtra(EXTRA_EPOCH_DAY, Long.MIN_VALUE)
                    if (epoch in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()) CheckIn(epoch) else null
                }
                else -> null
            }
        }

        /**
         * Deep link for a fresh launch only. A recreated activity (rotation, theme, process death)
         * or a relaunch from Recents still carries the original intent and must not reopen it.
         */
        fun fromLaunch(intent: Intent?, restored: Boolean): AppDeepLink? {
            if (restored || intent == null) return null
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
            return fromIntent(intent)
        }

        fun strip(intent: Intent?) {
            intent?.removeExtra(EXTRA_TYPE)
            intent?.removeExtra(EXTRA_EPOCH_DAY)
        }

        fun toIntent(context: Context, link: AppDeepLink): Intent {
            return Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                when (link) {
                    is CheckIn -> {
                        putExtra(EXTRA_TYPE, TYPE_CHECKIN)
                        putExtra(EXTRA_EPOCH_DAY, link.epochDay)
                    }
                }
            }
        }
    }
}
