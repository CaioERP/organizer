package com.personalorganizer.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors

/** Campo de busca de no mínimo 48 dp: ícone de lupa à esquerda, fundo `surface` e raio `shapes.medium`. */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    contentDescription: String,
    clearContentDescription: String,
    modifier: Modifier = Modifier,
    iconTestTag: String? = null,
) {
    val colors = MaterialTheme.organizerColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(colors.surface)
            .border(1.dp, colors.outline, MaterialTheme.shapes.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = OrganizerIcons.Search,
            contentDescription = null,
            tint = colors.soft,
            modifier = Modifier
                .padding(horizontal = Space.m)
                .size(24.dp)
                .then(if (iconTestTag != null) Modifier.testTag(iconTestTag) else Modifier),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            modifier = Modifier
                .weight(1f)
                .semantics { this.contentDescription = contentDescription },
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.soft,
                        )
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            OrganizerIconButton(
                icon = OrganizerIcons.Close,
                contentDescription = clearContentDescription,
                onClick = { onQueryChange("") },
            )
        }
    }
}
