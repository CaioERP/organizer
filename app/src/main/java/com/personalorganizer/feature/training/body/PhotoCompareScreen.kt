package com.personalorganizer.feature.training.body

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.repo.ProgressPhoto
import com.personalorganizer.ui.common.OrganizerIconButton
import com.personalorganizer.ui.common.ScreenTitle
import com.personalorganizer.ui.common.ZoomableImage
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.io.File

@Composable
fun PhotoCompareScreen(
    firstId: Long,
    secondId: Long,
    container: AppContainer,
    onBack: () -> Unit,
) {
    val pairState by produceState<Pair<Boolean, Pair<ProgressPhoto, ProgressPhoto>?>>(
        initialValue = false to null,
        key1 = firstId,
        key2 = secondId,
    ) {
        container.body.observePhotos().collect { list ->
            value = true to orderForCompare(list, firstId, secondId)
        }
    }
    val (loaded, pair) = pairState
    var popped by remember { mutableStateOf(false) }
    LaunchedEffect(loaded, pair) {
        if (loaded && pair == null && !popped) {
            popped = true
            onBack()
        }
    }

    PhotoCompareContent(
        pair = pair,
        progressFile = container.workoutMedia::progressFile,
        onBack = onBack,
    )
}

@Composable
internal fun PhotoCompareContent(
    pair: Pair<ProgressPhoto, ProgressPhoto>?,
    progressFile: (String) -> File,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val missingText = stringResource(R.string.progress_photo_missing)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.s, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            OrganizerIconButton(
                icon = OrganizerIcons.Back,
                contentDescription = stringResource(R.string.common_back),
                onClick = onBack,
            )
            ScreenTitle(
                text = stringResource(R.string.progress_photos_compare),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
        }

        if (pair != null) {
            val (left, right) = pair
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = Space.s, vertical = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                ComparePane(
                    photo = left,
                    file = progressFile(left.fileName),
                    missingText = missingText,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                ComparePane(
                    photo = right,
                    file = progressFile(right.fileName),
                    missingText = missingText,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun ComparePane(
    photo: ProgressPhoto,
    file: File,
    missingText: String,
    modifier: Modifier = Modifier,
) {
    val date = formatFullDate(photo.day)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ZoomableImage(
            file = file,
            description = stringResource(R.string.progress_photo_compare_cd, date),
            missingText = missingText,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Text(
            text = date,
            style = MaterialTheme.typography.bodyMedium.merge(OrganizerTextStyles.numeric),
            color = MaterialTheme.organizerColors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = Space.s, bottom = Space.xs),
        )
    }
}

/**
 * Mais antiga à esquerda; na mesma data, a adicionada antes.
 * [photos] vem de `observePhotos()` (dia mais recente primeiro; no mesmo dia, adicionada depois primeiro),
 * então um índice maior na lista significa uma foto mais antiga.
 */
internal fun orderForCompare(
    photos: List<ProgressPhoto>,
    firstId: Long,
    secondId: Long,
): Pair<ProgressPhoto, ProgressPhoto>? {
    val indexed = photos.withIndex()
    val a = indexed.firstOrNull { it.value.id == firstId } ?: return null
    val b = indexed.firstOrNull { it.value.id == secondId } ?: return null
    val ordered = listOf(a, b).sortedWith(
        compareBy<IndexedValue<ProgressPhoto>> { it.value.day }.thenByDescending { it.index },
    )
    return ordered[0].value to ordered[1].value
}
