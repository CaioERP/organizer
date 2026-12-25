package com.personalorganizer.ui.nav

import android.content.Context
import android.content.Intent
import com.personalorganizer.MainActivity
import java.time.LocalDate

sealed interface AppDeepLink {
    data class CheckIn(val epochDay: Long) : AppDeepLink
    data class SaveLink(val text: String) : AppDeepLink
    data object NewNote : AppDeepLink
    data object NewLink : AppDeepLink
    data object Today : AppDeepLink

    /** O treino em andamento. Sem id: o app abre o que houver. [discard] só nasce dentro do app. */
    data class Workout(val discard: Boolean = false) : AppDeepLink

    companion object {
        const val EXTRA_TYPE = "deeplink_type"
        const val EXTRA_EPOCH_DAY = "deeplink_epoch_day"
        const val EXTRA_TEXT = "deeplink_text"
        const val TYPE_CHECKIN = "checkin"
        const val TYPE_SAVE_LINK = "save_link"
        const val TYPE_NEW_NOTE = "new_note"
        const val TYPE_NEW_LINK = "new_link"
        const val TYPE_TODAY = "today"
        const val TYPE_WORKOUT = "workout"

        fun fromIntent(intent: Intent?): AppDeepLink? {
            if (intent == null) return null
            if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/plain") == true) {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
                if (!shared.isNullOrBlank()) {
                    return SaveLink(shared)
                }
            }
            return when (intent.getStringExtra(EXTRA_TYPE)) {
                TYPE_CHECKIN -> {
                    val epoch = intent.getLongExtra(EXTRA_EPOCH_DAY, Long.MIN_VALUE)
                    if (epoch in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()) CheckIn(epoch) else null
                }
                TYPE_SAVE_LINK -> {
                    intent.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let(::SaveLink)
                }
                TYPE_NEW_NOTE -> NewNote
                TYPE_NEW_LINK -> NewLink
                TYPE_TODAY -> Today
                TYPE_WORKOUT -> Workout()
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
            if (intent == null) return
            intent.removeExtra(EXTRA_TYPE)
            intent.removeExtra(EXTRA_EPOCH_DAY)
            intent.removeExtra(EXTRA_TEXT)
            intent.removeExtra(Intent.EXTRA_TEXT)
            intent.removeExtra(Intent.EXTRA_SUBJECT)
            if (intent.action == Intent.ACTION_SEND) {
                intent.action = null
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
                    is SaveLink -> {
                        putExtra(EXTRA_TYPE, TYPE_SAVE_LINK)
                        putExtra(EXTRA_TEXT, link.text)
                    }
                    NewNote -> putExtra(EXTRA_TYPE, TYPE_NEW_NOTE)
                    NewLink -> putExtra(EXTRA_TYPE, TYPE_NEW_LINK)
                    Today -> putExtra(EXTRA_TYPE, TYPE_TODAY)
                    is Workout -> putExtra(EXTRA_TYPE, TYPE_WORKOUT)
                }
            }
        }
    }
}
