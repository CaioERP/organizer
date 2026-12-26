package com.personalorganizer.ui.nav

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.personalorganizer.MainActivity
import java.time.LocalDate

sealed interface AppDeepLink {
    data class CheckIn(val epochDay: Long) : AppDeepLink
    data class SaveLink(val text: String) : AppDeepLink
    data object NewNote : AppDeepLink
    data object NewLink : AppDeepLink
    data object Today : AppDeepLink

    /**
     * O treino em andamento. Sem id: o app abre o que houver. [discard] e [sessionId] só nascem dentro do app: o pedido
     * de descarte vale para aquele treino, e não para outro que tenha entrado em andamento enquanto a pessoa se autenticava.
     */
    data class Workout(val discard: Boolean = false, val sessionId: Long? = null) : AppDeepLink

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

        private const val KEY_PENDING_LINK = "pending_deep_link"
        private const val KEY_WORKOUT_DISCARD = "pending_workout_discard"
        private const val KEY_WORKOUT_SESSION_ID = "pending_workout_session_id"

        fun fromIntent(intent: Intent?): AppDeepLink? {
            if (intent == null) return null
            if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/plain") == true) {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
                if (!shared.isNullOrBlank()) {
                    return SaveLink(shared)
                }
            }
            return fromExtras(intent.extras, allowDiscard = false)
        }

        private fun fromExtras(extras: Bundle?, allowDiscard: Boolean): AppDeepLink? {
            if (extras == null) return null
            return when (extras.getString(EXTRA_TYPE)) {
                TYPE_CHECKIN -> {
                    val epoch = extras.getLong(EXTRA_EPOCH_DAY, Long.MIN_VALUE)
                    if (epoch in LocalDate.MIN.toEpochDay()..LocalDate.MAX.toEpochDay()) CheckIn(epoch) else null
                }
                TYPE_SAVE_LINK -> extras.getString(EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let(::SaveLink)
                TYPE_NEW_NOTE -> NewNote
                TYPE_NEW_LINK -> NewLink
                TYPE_TODAY -> Today
                TYPE_WORKOUT -> {
                    val discard = allowDiscard && extras.getBoolean(KEY_WORKOUT_DISCARD, false)
                    val sessionId = if (allowDiscard && extras.containsKey(KEY_WORKOUT_SESSION_ID)) {
                        extras.getLong(KEY_WORKOUT_SESSION_ID)
                    } else {
                        null
                    }
                    Workout(discard = discard, sessionId = sessionId)
                }
                else -> null
            }
        }

        fun writeToBundle(outState: Bundle, link: AppDeepLink?) {
            if (link == null) {
                outState.remove(KEY_PENDING_LINK)
            } else {
                outState.putBundle(KEY_PENDING_LINK, link.toBundle(allowDiscard = true))
            }
        }

        fun fromBundle(savedInstanceState: Bundle?): AppDeepLink? =
            fromExtras(savedInstanceState?.getBundle(KEY_PENDING_LINK), allowDiscard = true)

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

        private fun AppDeepLink.toBundle(allowDiscard: Boolean): Bundle = Bundle().apply {
            when (this@toBundle) {
                is CheckIn -> {
                    putString(EXTRA_TYPE, TYPE_CHECKIN)
                    putLong(EXTRA_EPOCH_DAY, epochDay)
                }
                is SaveLink -> {
                    putString(EXTRA_TYPE, TYPE_SAVE_LINK)
                    putString(EXTRA_TEXT, text)
                }
                NewNote -> putString(EXTRA_TYPE, TYPE_NEW_NOTE)
                NewLink -> putString(EXTRA_TYPE, TYPE_NEW_LINK)
                Today -> putString(EXTRA_TYPE, TYPE_TODAY)
                is Workout -> {
                    putString(EXTRA_TYPE, TYPE_WORKOUT)
                    if (allowDiscard && discard) putBoolean(KEY_WORKOUT_DISCARD, true)
                    if (allowDiscard && sessionId != null) putLong(KEY_WORKOUT_SESSION_ID, sessionId)
                }
            }
        }

        fun toIntent(context: Context, link: AppDeepLink): Intent {
            return Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtras(link.toBundle(allowDiscard = false))
            }
        }
    }
}
