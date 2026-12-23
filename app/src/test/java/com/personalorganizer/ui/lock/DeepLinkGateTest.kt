package com.personalorganizer.ui.lock

import com.personalorganizer.ui.nav.AppDeepLink
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeepLinkGateTest {
    @Test
    fun coveredHoldsTheLinkBack() {
        assertNull(deepLinkForNav(covered = true, pending = AppDeepLink.NewNote))
        assertNull(deepLinkForNav(covered = true, pending = AppDeepLink.SaveLink("https://exemplo.com")))
    }

    @Test
    fun uncoveredDeliversTheLink() {
        assertEquals(AppDeepLink.NewNote, deepLinkForNav(covered = false, pending = AppDeepLink.NewNote))
    }

    @Test
    fun nothingPendingStaysNull() {
        assertNull(deepLinkForNav(covered = false, pending = null))
    }
}
