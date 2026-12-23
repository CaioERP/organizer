package com.personalorganizer.ui.lock

import androidx.activity.compose.BackHandler
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalorganizer.R
import com.personalorganizer.ui.theme.Space

/**
 * Camada opaca sobre o app. [onUnlock] é chamado quando a tela aparece (abre o prompt sozinho)
 * e quando o usuário toca em "Desbloquear" depois de cancelar. [onBack] trata o Voltar (manda a
 * task para trás) em vez de desempilhar as telas escondidas.
 */
@Composable
fun LockScreen(onUnlock: () -> Unit, onBack: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    BackHandler(onBack = onBack)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Engole os toques: o app embaixo continua composto, mas não recebe nada.
            .pointerInput(Unit) {},
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = Space.screen),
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
        }
    }
}

/** O deep link só chega ao [com.personalorganizer.ui.nav.AppNav] com o app descoberto; antes disso fica guardado. */
fun <T : Any> deepLinkForNav(covered: Boolean, pending: T?): T? = if (covered) null else pending
