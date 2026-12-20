package com.personalorganizer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.nav.AppNav
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepLinkFlow = MutableStateFlow<AppDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkFlow.value = AppDeepLink.fromLaunch(intent, restored = savedInstanceState != null)
        val container = (application as App).container
        container.appScope.launch {
            container.updates.checkIfDue()
        }
        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            val pendingDeepLink by deepLinkFlow.collectAsState()
            OrganizerTheme(mode = settings.theme) {
                AppNav(
                    container = container,
                    pendingDeepLink = pendingDeepLink,
                    onConsumeDeepLink = {
                        deepLinkFlow.value = null
                        AppDeepLink.strip(intent)
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val link = AppDeepLink.fromIntent(intent)
        if (link != null) {
            deepLinkFlow.value = link
        }
    }
}
