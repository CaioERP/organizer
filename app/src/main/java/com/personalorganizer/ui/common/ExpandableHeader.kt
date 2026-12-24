package com.personalorganizer.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.personalorganizer.R

/**
 * O que o leitor de tela precisa saber de um cabeçalho que abre e fecha uma seção: que é um título,
 * que é um botão e se está aberto. O clique e o alvo de 48 dp ficam com quem chama.
 */
@Composable
fun Modifier.expandableHeaderSemantics(expanded: Boolean): Modifier {
    val state = stringResource(if (expanded) R.string.a11y_expanded else R.string.a11y_collapsed)
    return semantics {
        heading()
        role = Role.Button
        stateDescription = state
    }
}
