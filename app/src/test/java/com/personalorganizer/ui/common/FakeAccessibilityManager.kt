package com.personalorganizer.ui.common

import androidx.compose.ui.platform.AccessibilityManager

/** Sistema que pede um prazo maior que o padrão; guarda o que foi perguntado. */
class FakeAccessibilityManager(var timeoutMillis: Long) : AccessibilityManager {
    val queries = mutableListOf<List<Any>>()

    override fun calculateRecommendedTimeoutMillis(
        originalTimeoutMillis: Long,
        containsIcons: Boolean,
        containsText: Boolean,
        containsControls: Boolean,
    ): Long {
        queries += listOf(originalTimeoutMillis, containsIcons, containsText, containsControls)
        return timeoutMillis
    }
}
