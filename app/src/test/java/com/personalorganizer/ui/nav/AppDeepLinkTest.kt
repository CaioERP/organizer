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
}
