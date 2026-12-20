package com.personalorganizer.ui.nav

import android.content.Context
import android.content.Intent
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
}
