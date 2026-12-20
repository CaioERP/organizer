package com.personalorganizer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.ui.nav.AppNav
import com.personalorganizer.ui.theme.OrganizerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as App).container
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            OrganizerTheme(mode = settings.theme) {
                AppNav(container = container)
            }
        }
    }
}
