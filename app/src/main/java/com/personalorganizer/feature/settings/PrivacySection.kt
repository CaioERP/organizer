package com.personalorganizer.feature.settings

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.core.lock.BiometricGate
import com.personalorganizer.core.lock.LockAvailability
import com.personalorganizer.ui.common.ListItemRow
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.launch

/** Seção "Privacidade": liga e desliga o bloqueio do app. Ligar exige autenticar antes. */
@Composable
fun PrivacySection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by container.lockPreferences.enabled.collectAsState(initial = false)
    var availability by remember { mutableStateOf(BiometricGate.availability(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        availability = BiometricGate.availability(context)
    }
    val canUse = availability == LockAvailability.Available

    SectionTitle(stringResource(R.string.settings_section_privacy))
    ListItemRow(
        icon = OrganizerIcons.Lock,
        title = stringResource(R.string.settings_app_lock_title),
        trailing = {
            Switch(
                checked = enabled,
                // Já ligado, o usuário sempre consegue desligar, mesmo sem bloqueio de tela.
                enabled = canUse || enabled,
                onCheckedChange = { wantsOn ->
                    if (!wantsOn) {
                        scope.launch { container.lockPreferences.setEnabled(false) }
                    } else {
                        val activity = context.findFragmentActivity()
                        if (activity != null && canUse) {
                            BiometricGate.authenticate(
                                activity = activity,
                                title = activity.getString(R.string.settings_app_lock_prompt_title),
                                onSuccess = { scope.launch { container.lockPreferences.setEnabled(true) } },
                                onCancel = {},
                            )
                        }
                    }
                },
            )
        },
    )
    // Fora do ListItemRow, que corta o subtítulo em 2 linhas: o aviso sobre widgets precisa aparecer inteiro.
    Text(
        text = stringResource(R.string.settings_app_lock_desc),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.organizerColors.soft,
        modifier = Modifier.padding(bottom = Space.s),
    )
    if (!canUse && !enabled) {
        Text(
            text = stringResource(R.string.settings_app_lock_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.organizerColors.soft,
            modifier = Modifier.padding(bottom = Space.s),
        )
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return null
}
