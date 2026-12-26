package com.personalorganizer.ui.nav

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
class AppDeepLinkTest {
    @Test
    fun roundTrip_checkIn() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val intent = AppDeepLink.toIntent(ctx, AppDeepLink.CheckIn(20441L))
        assertEquals(AppDeepLink.CheckIn(20441L), AppDeepLink.fromIntent(intent))
    }

    @Test
    fun fromIntent_withoutExtras_isNull() {
        assertNull(AppDeepLink.fromIntent(Intent()))
        assertNull(AppDeepLink.fromIntent(null))
    }

    @Test
    fun fromIntent_outOfRangeEpochDay_isNull() {
        val intent = Intent()
            .putExtra(AppDeepLink.EXTRA_TYPE, AppDeepLink.TYPE_CHECKIN)
            .putExtra(AppDeepLink.EXTRA_EPOCH_DAY, Long.MAX_VALUE)
        assertNull(AppDeepLink.fromIntent(intent))
    }

    @Test
    fun fromLaunch_ignoresRestoredOrHistoryLaunches() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val intent = AppDeepLink.toIntent(ctx, AppDeepLink.CheckIn(20441L))
        assertEquals(AppDeepLink.CheckIn(20441L), AppDeepLink.fromLaunch(intent, restored = false))
        assertNull(AppDeepLink.fromLaunch(intent, restored = true))
        val fromRecents = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(AppDeepLink.fromLaunch(fromRecents, restored = false))
    }

    @Test
    fun strip_removesDeepLinkExtras() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val intent = AppDeepLink.toIntent(ctx, AppDeepLink.CheckIn(20441L))
        AppDeepLink.strip(intent)
        assertNull(AppDeepLink.fromIntent(intent))
    }

    @Test
    fun roundTrip_saveLink() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val intent = AppDeepLink.toIntent(ctx, AppDeepLink.SaveLink("olha https://x.com/abc"))
        assertEquals(AppDeepLink.SaveLink("olha https://x.com/abc"), AppDeepLink.fromIntent(intent))
        AppDeepLink.strip(intent)
        assertNull(AppDeepLink.fromIntent(intent))
    }

    @Test
    fun actionSendTextPlain_producesSaveLink_andStripsCleanly() {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "https://example.com/post")
        }
        assertEquals(
            AppDeepLink.SaveLink("https://example.com/post"),
            AppDeepLink.fromLaunch(sendIntent, restored = false),
        )
        assertNull(AppDeepLink.fromLaunch(sendIntent, restored = true))
        val fromRecents = Intent(sendIntent).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(AppDeepLink.fromLaunch(fromRecents, restored = false))

        AppDeepLink.strip(sendIntent)
        assertNull(AppDeepLink.fromIntent(sendIntent))
    }

    @Test
    fun roundTrip_newNoteAndNewLink() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()

        val noteIntent = AppDeepLink.toIntent(ctx, AppDeepLink.NewNote)
        assertEquals(AppDeepLink.NewNote, AppDeepLink.fromIntent(noteIntent))
        AppDeepLink.strip(noteIntent)
        assertNull(AppDeepLink.fromIntent(noteIntent))

        val linkIntent = AppDeepLink.toIntent(ctx, AppDeepLink.NewLink)
        assertEquals(AppDeepLink.NewLink, AppDeepLink.fromIntent(linkIntent))
        AppDeepLink.strip(linkIntent)
        assertNull(AppDeepLink.fromIntent(linkIntent))

        val todayIntent = AppDeepLink.toIntent(ctx, AppDeepLink.Today)
        assertEquals(AppDeepLink.Today, AppDeepLink.fromIntent(todayIntent))
        AppDeepLink.strip(todayIntent)
        assertNull(AppDeepLink.fromIntent(todayIntent))
    }

    @Test
    fun workoutAction_hasNoId() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()

        val intent = AppDeepLink.toIntent(ctx, AppDeepLink.Workout())

        assertEquals(setOf(AppDeepLink.EXTRA_TYPE), intent.extras!!.keySet())
        assertEquals(AppDeepLink.Workout(), AppDeepLink.fromIntent(intent))
        // O descarte só nasce dentro do app: um intent de fora não o pede, com extra nenhum.
        intent.putExtra("discard", true).putExtra("deeplink_discard", true).putExtra("sessionId", 1L)
        assertEquals(AppDeepLink.Workout(discard = false), AppDeepLink.fromIntent(intent))
        AppDeepLink.strip(intent)
        assertNull(AppDeepLink.fromIntent(intent))
    }

    @Test
    fun bundleRoundTrip_preservesPendingLinks_andNullClears() {
        val links = listOf(
            AppDeepLink.CheckIn(20441L),
            AppDeepLink.SaveLink("https://example.com/pendente"),
            AppDeepLink.NewNote,
            AppDeepLink.NewLink,
            AppDeepLink.Today,
            AppDeepLink.Workout(),
        )
        for (link in links) {
            val state = Bundle()
            AppDeepLink.writeToBundle(state, link)
            assertEquals(link, AppDeepLink.fromBundle(state))
        }

        val cleared = Bundle()
        AppDeepLink.writeToBundle(cleared, AppDeepLink.SaveLink("https://example.com"))
        AppDeepLink.writeToBundle(cleared, null)
        assertNull(AppDeepLink.fromBundle(cleared))
        assertNull(AppDeepLink.fromBundle(null))
    }

    @Test
    fun bundleRoundTrip_preservesWorkoutDiscardAndSessionId_whileIntentIgnoresThem() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val discardLink = AppDeepLink.Workout(discard = true, sessionId = 42L)
        val state = Bundle()
        AppDeepLink.writeToBundle(state, discardLink)

        assertEquals(discardLink, AppDeepLink.fromBundle(state))

        val intent = AppDeepLink.toIntent(ctx, discardLink)
        assertEquals(setOf(AppDeepLink.EXTRA_TYPE), intent.extras!!.keySet())
        assertEquals(AppDeepLink.Workout(discard = false, sessionId = null), AppDeepLink.fromIntent(intent))
    }
}
