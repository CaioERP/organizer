package com.personalorganizer.ui.icons

import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OrganizerIconsTest {
    @Test
    fun allIcons_haveAtLeast27UniqueNames() {
        val all = OrganizerIcons.all
        assertTrue(all.size >= 27, "Expected >= 27 icons, got ${all.size}")
        assertEquals(all.size, all.map { it.first }.toSet().size, "Icon names must be unique")
    }

    @Test
    fun allIcons_use24dpOn24Viewport() {
        OrganizerIcons.all.forEach { (name, vector) ->
            assertEquals(24.dp, vector.defaultWidth, "$name width")
            assertEquals(24.dp, vector.defaultHeight, "$name height")
            assertEquals(24f, vector.viewportWidth, "$name viewportWidth")
            assertEquals(24f, vector.viewportHeight, "$name viewportHeight")
        }
    }
}
