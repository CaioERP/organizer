package com.personalorganizer.ui.theme

import com.personalorganizer.MainActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppThemeManifestTest {
    @Test
    fun mainActivityHasNoActionBar() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertNotNull(activity.window.decorView)
        assertNull(activity.actionBar)
    }
}
