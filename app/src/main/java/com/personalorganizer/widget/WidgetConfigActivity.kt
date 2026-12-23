package com.personalorganizer.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.personalorganizer.App
import com.personalorganizer.R
import com.personalorganizer.core.lock.BiometricGate
import com.personalorganizer.core.lock.LockGate
import com.personalorganizer.core.lock.lockGate
import com.personalorganizer.data.settings.Settings
import com.personalorganizer.domain.model.AnswerType
import com.personalorganizer.ui.nav.AppDeepLink
import com.personalorganizer.ui.theme.OrganizerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

suspend fun readSavedWidgetCategoryId(context: Context, appWidgetId: Int): Long? {
    val manager = GlanceAppWidgetManager(context)
    val glanceId = manager.getGlanceIdBy(appWidgetId)
    val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
    return prefs[WidgetPrefs.CATEGORY_ID]
}

class WidgetConfigActivity : FragmentActivity() {
    /** Só vira true depois da checagem do bloqueio; até lá a tela é só o fundo, sem a lista de categorias. */
    private var authorized by mutableStateOf(false)
    private var promptShown = false

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_AUTHORIZED, authorized)
        outState.putBoolean(STATE_PROMPT_SHOWN, promptShown)
    }

    private fun cancelAndFinish() {
        setResult(RESULT_CANCELED)
        finish()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val providerClass = AppWidgetManager.getInstance(this)
            .getAppWidgetInfo(appWidgetId)?.provider?.className
        val targetType = when (providerClass) {
            YesNoWidgetReceiver::class.java.name -> AnswerType.YES_NO
            CounterWidgetReceiver::class.java.name -> AnswerType.NUMBER
            else -> {
                finish()
                return
            }
        }

        val container = (application as App).container
        authorized = savedInstanceState?.getBoolean(STATE_AUTHORIZED) ?: false
        promptShown = savedInstanceState?.getBoolean(STATE_PROMPT_SHOWN) ?: false

        // Registrado no onCreate: se a tela girar com o prompt aberto, o resultado chega à Activity nova.
        val prompt = BiometricGate.createPrompt(
            activity = this,
            onSuccess = { authorized = true },
            onCancel = { cancelAndFinish() },
        )
        if (!authorized && !promptShown) {
            lifecycleScope.launch {
                val enabled = container.lockPreferences.enabled.first()
                when (lockGate(enabled, BiometricGate.availability(this@WidgetConfigActivity))) {
                    LockGate.Open -> authorized = true
                    LockGate.Authenticate -> {
                        promptShown = true
                        prompt.authenticate(BiometricGate.promptInfo(this@WidgetConfigActivity))
                    }
                }
            }
        }

        setContent {
            val settings by container.settings.settings.collectAsState(initial = Settings())
            val isAuthorized = authorized
            val allCategories by (if (isAuthorized) container.categories.observeAll() else emptyFlow())
                .collectAsState(initial = emptyList())
            val matching = allCategories.filter { !it.isArchived && it.type == targetType }
            val scope = rememberCoroutineScope()

            OrganizerTheme(mode = settings.theme) {
                if (!isAuthorized) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    )
                    return@OrganizerTheme
                }
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(stringResource(R.string.widget_config_title)) },
                        )
                    },
                ) { padding ->
                    if (matching.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(
                                    if (targetType == AnswerType.YES_NO) {
                                        R.string.widget_config_empty_yesno
                                    } else {
                                        R.string.widget_config_empty_number
                                    },
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    startActivity(AppDeepLink.toIntent(this@WidgetConfigActivity, AppDeepLink.Today))
                                    finish()
                                },
                            ) {
                                Text(stringResource(R.string.widget_config_open_app))
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(matching, key = { it.id }) { category ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    val manager = GlanceAppWidgetManager(this@WidgetConfigActivity)
                                                    val glanceId = manager.getGlanceIdBy(appWidgetId)
                                                    updateAppWidgetState(
                                                        this@WidgetConfigActivity,
                                                        PreferencesGlanceStateDefinition,
                                                        glanceId,
                                                    ) { prefs ->
                                                        prefs.toMutablePreferences().apply {
                                                            this[WidgetPrefs.CATEGORY_ID] = category.id
                                                        }
                                                    }
                                                    val widget = if (targetType == AnswerType.YES_NO) {
                                                        YesNoWidget()
                                                    } else {
                                                        CounterWidget()
                                                    }
                                                    widget.update(this@WidgetConfigActivity, glanceId)
                                                }
                                                setResult(
                                                    RESULT_OK,
                                                    Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                                                )
                                                finish()
                                            }
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${category.emoji} ${category.name}".trim(),
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val STATE_AUTHORIZED = "authorized"
        const val STATE_PROMPT_SHOWN = "prompt_shown"
    }
}
