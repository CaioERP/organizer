package com.personalorganizer.feature.training.exercises

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import com.personalorganizer.R
import com.personalorganizer.core.text.domainOf
import com.personalorganizer.domain.workout.ExerciseMediaKind
import com.personalorganizer.ui.common.LocalImage
import com.personalorganizer.ui.common.OrganizerOutlinedButton
import com.personalorganizer.ui.common.SectionTitle
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private const val BYTES_PER_MIB = 1024.0 * 1024.0
private const val DEFAULT_THUMB_MAX_PX = 960

@Composable
fun ExerciseMediaSection(
    mediaDraft: MediaDraft,
    copying: Boolean,
    saving: Boolean = false,
    usedBytes: Long,
    mediaErrorRes: Int?,
    resolveSavedFile: (String) -> File,
    onRecordOrPhoto: () -> Unit,
    onPickFromDevice: () -> Unit,
    onUseLink: () -> Unit,
    onChangeMedia: () -> Unit,
    onRemoveMedia: () -> Unit,
    onCancelCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.organizerColors
    val stackActions = LocalDensity.current.fontScale >= 1.5f

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        SectionTitle(
            text = stringResource(R.string.exercise_media_title),
            modifier = Modifier.padding(bottom = 0.dp),
        )

        if (mediaErrorRes != null) {
            Text(
                text = stringResource(mediaErrorRes),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.alert,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        if (copying) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    val copyingText = stringResource(R.string.exercise_media_copying)
                    val cancelCopyCd = stringResource(R.string.exercise_media_cancel_copy_cd)
                    Text(
                        text = copyingText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.soft,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = copyingText },
                        color = colors.action,
                        trackColor = colors.line,
                    )
                    OrganizerOutlinedButton(
                        onClick = onCancelCopy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = cancelCopyCd },
                    ) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            }
        } else if (mediaDraft is MediaDraft.None) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                OrganizerOutlinedButton(
                    onClick = onRecordOrPhoto,
                    enabled = !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.exercise_media_record_or_photo))
                }
                OrganizerOutlinedButton(
                    onClick = onPickFromDevice,
                    enabled = !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.exercise_media_pick_device))
                }
                OrganizerOutlinedButton(
                    onClick = onUseLink,
                    enabled = !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.exercise_media_use_link))
                }
            }
        } else {
            val mediaFile = when (mediaDraft) {
                is MediaDraft.Saved -> if (mediaDraft.kind != ExerciseMediaKind.LINK) resolveSavedFile(mediaDraft.value) else null
                is MediaDraft.New -> File(mediaDraft.staged.path)
                is MediaDraft.Link -> null
                MediaDraft.None -> null
            }
            val mediaKind = when (mediaDraft) {
                is MediaDraft.Saved -> mediaDraft.kind
                is MediaDraft.New -> mediaDraft.staged.kind
                is MediaDraft.Link -> ExerciseMediaKind.LINK
                MediaDraft.None -> ExerciseMediaKind.LINK
            }
            val linkUrl = when (mediaDraft) {
                is MediaDraft.Saved -> mediaDraft.value.takeIf { mediaDraft.kind == ExerciseMediaKind.LINK }
                is MediaDraft.Link -> mediaDraft.url
                else -> null
            }

            var isMissing by remember(mediaDraft) { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.medium)
                    .border(1.dp, colors.line, MaterialTheme.shapes.medium),
            ) {
                when (mediaKind) {
                    ExerciseMediaKind.PHOTO -> {
                        if (mediaFile != null) {
                            // Outro arquivo, outro estado: sem a chave, "ausente" -> "ausente" não reavalia o rótulo.
                            key(mediaFile.absolutePath) {
                                LocalImage(
                                    file = mediaFile,
                                    description = stringResource(R.string.exercise_media_preview_photo_cd),
                                    missingText = stringResource(R.string.progress_photo_missing),
                                    modifier = Modifier.fillMaxSize(),
                                    onMissingChanged = { isMissing = it },
                                )
                            }
                        }
                    }
                    ExerciseMediaKind.VIDEO -> {
                        if (mediaFile != null) {
                            key(mediaFile.absolutePath) {
                                ExerciseVideoThumbnail(
                                    file = mediaFile,
                                    description = stringResource(R.string.exercise_media_preview_video_cd),
                                    missingText = stringResource(R.string.exercise_media_missing_video),
                                    modifier = Modifier.fillMaxSize(),
                                    onMissingChanged = { isMissing = it },
                                )
                            }
                        }
                    }
                    ExerciseMediaKind.LINK -> {
                        isMissing = false
                        val domain = domainOf(linkUrl.orEmpty())
                        val linkCd = stringResource(R.string.exercise_media_preview_link_cd, domain)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colors.surfaceHigh)
                                .padding(Space.m)
                                .semantics { contentDescription = linkCd },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Space.xs),
                            ) {
                                Icon(
                                    imageVector = OrganizerIcons.Link,
                                    contentDescription = null,
                                    tint = colors.soft,
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = domain,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.ink,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

            val changeLabel = stringResource(
                if (isMissing) R.string.exercise_media_choose_another else R.string.exercise_media_change,
            )
            val kindNoun = stringResource(
                when (mediaKind) {
                    ExerciseMediaKind.VIDEO -> R.string.exercise_media_kind_video
                    ExerciseMediaKind.PHOTO -> R.string.exercise_media_kind_photo
                    ExerciseMediaKind.LINK -> R.string.exercise_media_kind_link
                },
            )
            val changeCd = stringResource(
                if (isMissing) R.string.exercise_media_choose_another_cd else R.string.exercise_media_change_cd,
                kindNoun,
            )
            val removeCd = stringResource(R.string.exercise_media_remove_cd, kindNoun)
            if (stackActions) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OrganizerOutlinedButton(
                        onClick = onChangeMedia,
                        enabled = !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = changeCd },
                    ) {
                        Text(changeLabel)
                    }
                    OrganizerOutlinedButton(
                        onClick = onRemoveMedia,
                        enabled = !saving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = removeCd },
                    ) {
                        Text(stringResource(R.string.exercise_media_remove))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    OrganizerOutlinedButton(
                        onClick = onChangeMedia,
                        enabled = !saving,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = changeCd },
                    ) {
                        Text(changeLabel)
                    }
                    OrganizerOutlinedButton(
                        onClick = onRemoveMedia,
                        enabled = !saving,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = removeCd },
                    ) {
                        Text(stringResource(R.string.exercise_media_remove))
                    }
                }
            }

            val mb = (usedBytes / BYTES_PER_MIB).roundToInt()
            Text(
                text = stringResource(R.string.exercise_media_storage_footer, mb),
                style = MaterialTheme.typography.bodySmall.merge(OrganizerTextStyles.numeric),
                color = colors.soft,
            )
        }
    }
}

private sealed interface VideoThumbState {
    data object Loading : VideoThumbState
    data class Frame(val bitmap: ImageBitmap) : VideoThumbState
    data object NoFrame : VideoThumbState
    data object Missing : VideoThumbState
}

@Composable
private fun ExerciseVideoThumbnail(
    file: File,
    description: String,
    missingText: String,
    modifier: Modifier = Modifier,
    onMissingChanged: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    BoxWithConstraints(modifier = modifier) {
        val reqWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else DEFAULT_THUMB_MAX_PX
        val reqHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else (reqWidth * 9) / 16
        val thumbState by produceState<VideoThumbState>(
            initialValue = VideoThumbState.Loading,
            key1 = file.absolutePath,
            key2 = reqWidth,
            key3 = reqHeight,
        ) {
            value = withContext(Dispatchers.IO) {
                if (!file.isFile) {
                    VideoThumbState.Missing
                } else {
                    val bitmap = extractVideoFrame(file, reqWidth, reqHeight)
                    if (bitmap != null) VideoThumbState.Frame(bitmap) else VideoThumbState.NoFrame
                }
            }
        }

        LaunchedEffect(thumbState) {
            onMissingChanged(thumbState is VideoThumbState.Missing)
        }

        when (val current = thumbState) {
            VideoThumbState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceHigh)
                        .semantics { contentDescription = description },
                )
            }
            is VideoThumbState.Frame -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = current.bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.surface.copy(alpha = 0.9f))
                            .border(1.dp, colors.line, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = OrganizerIcons.Play,
                            contentDescription = null,
                            tint = colors.ink,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            VideoThumbState.NoFrame -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceHigh)
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OrganizerIcons.Play,
                        contentDescription = null,
                        tint = colors.soft,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
            VideoThumbState.Missing -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceHigh)
                        .padding(Space.m)
                        .semantics { contentDescription = "$description, $missingText" },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.xs),
                    ) {
                        Icon(
                            imageVector = OrganizerIcons.Play,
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
                }
            }
        }
    }
}

private fun extractVideoFrame(file: File, reqWidth: Int, reqHeight: Int): ImageBitmap? {
    if (!file.isFile || reqWidth <= 0 || reqHeight <= 0) return null
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                -1L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                reqWidth,
                reqHeight,
            )
        } else {
            retriever.frameAtTime
        } ?: return null
        val scaled = scaleDownIfNeeded(raw, reqWidth, reqHeight)
        if (scaled !== raw) raw.recycle()
        scaled.asImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

private fun scaleDownIfNeeded(bitmap: Bitmap, reqWidth: Int, reqHeight: Int): Bitmap {
    if (bitmap.width <= reqWidth && bitmap.height <= reqHeight) return bitmap
    val ratio = minOf(reqWidth.toFloat() / bitmap.width, reqHeight.toFloat() / bitmap.height)
    val w = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
    val h = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
    return bitmap.scale(w, h)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureChoiceSheet(
    onCaptureVideo: () -> Unit,
    onCapturePhoto: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen, vertical = Space.s)
                .padding(bottom = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Text(
                text = stringResource(R.string.exercise_media_record_or_photo),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.organizerColors.ink,
                modifier = Modifier.padding(bottom = Space.xs),
            )
            OrganizerOutlinedButton(
                onClick = onCaptureVideo,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.exercise_media_capture_video))
            }
            OrganizerOutlinedButton(
                onClick = onCapturePhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.exercise_media_capture_photo))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplaceMediaSourceSheet(
    onRecordOrPhoto: () -> Unit,
    onPickFromDevice: () -> Unit,
    onUseLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.screen, vertical = Space.s)
                .padding(bottom = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Text(
                text = stringResource(R.string.exercise_media_change),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.organizerColors.ink,
                modifier = Modifier.padding(bottom = Space.xs),
            )
            OrganizerOutlinedButton(
                onClick = onRecordOrPhoto,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.exercise_media_record_or_photo))
            }
            OrganizerOutlinedButton(
                onClick = onPickFromDevice,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.exercise_media_pick_device))
            }
            OrganizerOutlinedButton(
                onClick = onUseLink,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.exercise_media_use_link))
            }
        }
    }
}

@Composable
fun ExerciseLinkDialog(
    text: String,
    errorRes: Int?,
    onTextChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.exercise_media_use_link)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                label = { Text(stringResource(R.string.exercise_media_link_label)) },
                isError = errorRes != null,
                supportingText = errorRes?.let { res ->
                    {
                        Text(
                            text = stringResource(res),
                            color = colors.alert,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onConfirm() }),
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.exercise_media_link_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
