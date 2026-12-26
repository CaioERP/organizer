package com.personalorganizer.ui.lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.theme.Space

/**
 * Tela de bloqueio; o app em si fica fora da composição (ver [LockGate]). [onUnlock] é chamado quando a
 * tela aparece (abre o prompt sozinho) e quando o usuário toca em "Desbloquear" depois de cancelar.
 * Com treino em andamento ([onReturnToWorkout] não nulo), mostra "Voltar ao treino" e o Voltar retorna
 * ao treino; caso contrário [onBack] manda a task para trás, sem encerrar a Activity.
 */
@Composable
fun LockScreen(
    onUnlock: () -> Unit,
    onBack: () -> Unit,
    onReturnToWorkout: (() -> Unit)? = null,
) {
    LaunchedEffect(Unit) { onUnlock() }
    BackHandler(onBack = onReturnToWorkout ?: onBack)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = Space.screen, vertical = Space.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(colorResource(R.color.ic_launcher_background)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(120.dp),
                )
            }
            Text(
                text = stringResource(R.string.lock_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Space.xl),
            )
            Button(
                onClick = onUnlock,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .padding(top = Space.xl)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.lock_action_unlock))
            }
            if (onReturnToWorkout != null) {
                OrganizerOutlinedButton(
                    onClick = onReturnToWorkout,
                    modifier = Modifier
                        .padding(top = Space.m)
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.lock_action_return_workout))
                }
            }
        }
    }
}
