package com.personalorganizer.feature.categories

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.R
import com.personalorganizer.data.catalog.CategoryTemplate
import com.personalorganizer.domain.model.Category
import com.personalorganizer.ui.theme.organizerColors
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.icons.OrganizerIcons
import com.personalorganizer.ui.common.OrganizerIconButton

@Composable
fun CategoriesScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreateNew: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    val vm: CategoriesViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CategoriesViewModel(repo = container.categories) as T
            }
        },
    )
    CategoriesScreen(
        viewModel = vm,
        onBack = onBack,
        onCreateNew = onCreateNew,
        onEdit = onEdit,
    )
}

@Composable
fun CategoriesScreen(
    viewModel: CategoriesViewModel,
    onBack: () -> Unit,
    onCreateNew: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val dragThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }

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
                .padding(horizontal = 20.dp, vertical = Space.l),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OrganizerIconButton(
                    icon = OrganizerIcons.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                )
                Text(
                    text = stringResource(R.string.categories_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Button(
                onClick = onCreateNew,
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = stringResource(R.string.categories_new),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.active.isNotEmpty()) {
                item(key = "header_active") {
                    SectionHeader(stringResource(R.string.categories_active))
                }
                itemsIndexed(state.active, key = { _, item -> "active_${item.id}" }) { index, category ->
                    ActiveCategoryRow(
                        category = category,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.active.lastIndex,
                        dragThresholdPx = dragThresholdPx,
                        onEdit = { onEdit(category.id) },
                        onMoveUp = { viewModel.move(index, index - 1) },
                        onMoveDown = { viewModel.move(index, index + 1) },
                        onArchive = { viewModel.archive(category.id) },
                    )
                }
            }

            if (state.catalogInactive.isNotEmpty()) {
                item(key = "header_catalog") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SectionHeader(stringResource(R.string.categories_from_catalog))
                }
                items(state.catalogInactive, key = { "catalog_${it.key}" }) { template ->
                    CatalogTemplateRow(
                        template = template,
                        onAdd = { viewModel.addFromCatalog(template.key) },
                    )
                }
            }

            if (state.archived.isNotEmpty()) {
                item(key = "header_archived") {
                    Spacer(modifier = Modifier.height(8.dp))
                    SectionHeader(stringResource(R.string.categories_archived))
                }
                items(state.archived, key = { "archived_${it.id}" }) { category ->
                    ArchivedCategoryRow(
                        category = category,
                        onRestore = { viewModel.unarchive(category.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
    )
}

@Composable
private fun ActiveCategoryRow(
    category: Category,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    dragThresholdPx: Float,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onArchive: () -> Unit,
) {
    val accent = MaterialTheme.organizerColors.category[category.colorIndex.coerceIn(0, MaterialTheme.organizerColors.category.lastIndex)]
    var dragAccum by remember(category.id) { mutableFloatStateOf(0f) }
    val moveUpCd = stringResource(R.string.categories_move_up)
    val moveDownCd = stringResource(R.string.categories_move_down)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit)
                .padding(horizontal = Space.m, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = OrganizerIcons.DragHandle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .pointerInput(category.id, canMoveUp, canMoveDown) {
                        detectVerticalDragGestures(
                            onDragEnd = { dragAccum = 0f },
                            onDragCancel = { dragAccum = 0f },
                        ) { _, dragAmount ->
                            dragAccum += dragAmount
                            if (dragAccum <= -dragThresholdPx && canMoveUp) {
                                dragAccum = 0f
                                onMoveUp()
                            } else if (dragAccum >= dragThresholdPx && canMoveDown) {
                                dragAccum = 0f
                                onMoveDown()
                            }
                        }
                    }
                    .padding(4.dp),
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Text(
                text = "${category.emoji} ${category.name}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (canMoveUp) {
                Text(
                    text = "↑",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .semantics { contentDescription = moveUpCd }
                        .clickable(onClick = onMoveUp)
                        .padding(Space.s),
                )
            }
            if (canMoveDown) {
                Text(
                    text = "↓",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .semantics { contentDescription = moveDownCd }
                        .clickable(onClick = onMoveDown)
                        .padding(Space.s),
                )
            }
            TextButton(onClick = onArchive) {
                Text(
                    text = stringResource(R.string.categories_archive),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CatalogTemplateRow(
    template: CategoryTemplate,
    onAdd: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.l, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${template.emoji} ${template.name}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAdd) {
                Text(
                    text = stringResource(R.string.categories_add),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun ArchivedCategoryRow(
    category: Category,
    onRestore: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.l, vertical = Space.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${category.emoji} ${category.name}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRestore) {
                Text(
                    text = stringResource(R.string.categories_restore),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
