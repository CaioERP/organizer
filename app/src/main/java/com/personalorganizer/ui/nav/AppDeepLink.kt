package com.personalorganizer.ui.nav

import android.content.Context
import android.content.Intent
import com.personalorganizer.MainActivity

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
                    if (epoch != Long.MIN_VALUE) CheckIn(epoch) else null
                }
                else -> null
            }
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
