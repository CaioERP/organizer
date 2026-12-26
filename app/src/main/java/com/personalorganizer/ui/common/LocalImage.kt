package com.personalorganizer.ui.common

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface DecodedImageState {
    data object Loading : DecodedImageState
    data class Ready(val bitmap: ImageBitmap) : DecodedImageState
    data object Missing : DecodedImageState
}

private const val DEFAULT_DECODE_MAX_PX = 1600
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f
private val MISSING_TEXT_MIN_WIDTH = 140.dp
private val MISSING_TEXT_MIN_HEIGHT = 120.dp

/**
 * Decodifica fora da thread principal, no tamanho pedido. Arquivo ausente ou ilegível: caixa `surfaceHigh`,
 * ícone e [missingText] (em espaços muito pequenos, só o ícone; informe o motivo na descrição).
 */
@Composable
fun LocalImage(
    file: File,
    description: String?,
    missingText: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    onMissingChanged: ((Boolean) -> Unit)? = null,
) {
    LocalImageSlot(
        file = file,
        description = description,
        missingText = missingText,
        modifier = modifier,
        contentScale = contentScale,
        zoomable = false,
        onMissingChanged = onMissingChanged,
    )
}

/** Zoom e arraste de uma imagem, cada uso com o próprio estado. */
@Composable
fun ZoomableImage(
    file: File,
    description: String,
    missingText: String,
    modifier: Modifier = Modifier,
) {
    LocalImageSlot(
        file = file,
        description = description,
        missingText = missingText,
        modifier = modifier.clipToBounds(),
        contentScale = ContentScale.Fit,
        zoomable = true,
        onMissingChanged = null,
    )
}

@Composable
private fun LocalImageSlot(
    file: File,
    description: String?,
    missingText: String,
    modifier: Modifier,
    contentScale: ContentScale,
    zoomable: Boolean,
    onMissingChanged: ((Boolean) -> Unit)?,
) {
    val colors = MaterialTheme.organizerColors
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val reqWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else DEFAULT_DECODE_MAX_PX
        val reqHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else reqWidth
        val showMissingText = maxWidth >= MISSING_TEXT_MIN_WIDTH && maxHeight >= MISSING_TEXT_MIN_HEIGHT
        val state by produceState<DecodedImageState>(
            initialValue = DecodedImageState.Loading,
            key1 = file.absolutePath,
            key2 = reqWidth,
            key3 = reqHeight,
        ) {
            if (reqWidth <= 0 || reqHeight <= 0) return@produceState
            val decoded = withContext(Dispatchers.IO) {
                decodeSampledBitmap(file, reqWidth, reqHeight)
            }
            value = if (decoded != null) DecodedImageState.Ready(decoded) else DecodedImageState.Missing
        }

        LaunchedEffect(state, onMissingChanged) {
            onMissingChanged?.invoke(state is DecodedImageState.Missing)
        }

        when (val current = state) {
            DecodedImageState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceHigh)
                        .then(
                            if (description != null) {
                                Modifier.semantics { contentDescription = description }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            is DecodedImageState.Ready -> {
                if (zoomable) {
                    val boxW = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else 0f
                    val boxH = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else 0f
                    var scale by remember(file.absolutePath) { mutableFloatStateOf(MIN_ZOOM) }
                    var offset by remember(file.absolutePath) { mutableStateOf(Offset.Zero) }
                    val transformState = rememberTransformableState { _, zoomChange, panChange, _ ->
                        val nextScale = (scale * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                        scale = nextScale
                        if (nextScale > MIN_ZOOM) {
                            val maxX = ((nextScale - 1f) * boxW / 2f).coerceAtLeast(0f)
                            val maxY = ((nextScale - 1f) * boxH / 2f).coerceAtLeast(0f)
                            val candidate = offset + panChange
                            offset = Offset(
                                x = candidate.x.coerceIn(-maxX, maxX),
                                y = candidate.y.coerceIn(-maxY, maxY),
                            )
                        } else {
                            offset = Offset.Zero
                        }
                    }
                    Image(
                        bitmap = current.bitmap,
                        contentDescription = description,
                        contentScale = contentScale,
                        modifier = Modifier
                            .fillMaxSize()
                            .transformable(state = transformState)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y,
                            ),
                    )
                } else {
                    Image(
                        bitmap = current.bitmap,
                        contentDescription = description,
                        contentScale = contentScale,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            DecodedImageState.Missing -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceHigh)
                        .then(
                            if (description != null) {
                                Modifier.semantics { contentDescription = description }
                            } else {
                                Modifier
                            },
                        )
                        .padding(Space.s),
                    contentAlignment = Alignment.Center,
                ) {
                    if (showMissingText) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically),
                        ) {
                            Icon(
                                imageVector = OrganizerIcons.Photo,
                                contentDescription = null,
                                tint = colors.soft,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = missingText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.soft,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        Icon(
                            imageVector = OrganizerIcons.Photo,
                            contentDescription = null,
                            tint = colors.soft,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): ImageBitmap? {
    if (!file.isFile) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val targetW = reqWidth.coerceAtLeast(1)
        val targetH = reqHeight.coerceAtLeast(1)
        var sample = 1
        if (bounds.outHeight > targetH || bounds.outWidth > targetW) {
            val halfHeight = bounds.outHeight / 2
            val halfWidth = bounds.outWidth / 2
            while (halfHeight / sample >= targetH && halfWidth / sample >= targetW) {
                sample *= 2
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()
}
