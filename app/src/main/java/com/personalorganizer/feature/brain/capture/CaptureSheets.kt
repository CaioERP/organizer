package com.personalorganizer.feature.brain.capture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.feature.brain.QuickCaptureSheet
import com.personalorganizer.feature.brain.debts.DebtEditorSheet
import com.personalorganizer.feature.brain.lists.ListEditorDialog
import com.personalorganizer.feature.brain.tasks.TaskEditorSheet
import com.personalorganizer.feature.brain.watch.WatchEditorSheet

internal enum class CaptureSheet { MENU, TASK, LIST, WATCH, DEBT }

private const val NO_ID = -1L

/** Which quick capture sheet is open (one at a time) and, when editing, the id of the item. */
@Stable
class CaptureState internal constructor() {
    internal var sheet: CaptureSheet? by mutableStateOf(null)
        private set
    internal var editingId: Long? by mutableStateOf(null)
        private set

    fun openMenu() = show(CaptureSheet.MENU)
    fun editTask(id: Long) = show(CaptureSheet.TASK, id)
    fun editWatch(id: Long) = show(CaptureSheet.WATCH, id)
    fun editDebt(id: Long) = show(CaptureSheet.DEBT, id)

    internal fun newTask() = show(CaptureSheet.TASK)
    internal fun newList() = show(CaptureSheet.LIST)
    internal fun newWatch() = show(CaptureSheet.WATCH)
    internal fun newDebt() = show(CaptureSheet.DEBT)

    internal fun close() = show(null)

    private fun show(next: CaptureSheet?, id: Long? = null) {
        sheet = next
        editingId = id
    }

    internal companion object {
        val Saver: Saver<CaptureState, Any> = listSaver(
            save = { listOf(it.sheet?.name.orEmpty(), it.editingId ?: NO_ID) },
            restore = { saved ->
                CaptureState().apply {
                    show(
                        next = CaptureSheet.entries.firstOrNull { it.name == saved[0] },
                        id = (saved[1] as Long).takeIf { it != NO_ID },
                    )
                }
            },
        )
    }
}

/** A [CaptureState] that survives rotation and process recreation. */
@Composable
fun rememberCaptureState(): CaptureState = rememberSaveable(saver = CaptureState.Saver) { CaptureState() }

/** The quick capture sheets: the menu and the task, list, watch item and debt editors. */
@Composable
fun CaptureSheets(
    state: CaptureState,
    container: AppContainer,
    onNewNote: () -> Unit,
    onNewLink: () -> Unit,
    onNewReminder: () -> Unit,
    onNewDate: () -> Unit,
    onOpenList: (Long) -> Unit,
) {
    val vm: CaptureViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = with(container) {
                CaptureViewModel(tasks, lists, watchItems, debts, tags) as T
            }
        },
    )
    val data by vm.data.collectAsState()
    val sheet = state.sheet
    val id = state.editingId

    val editingTask = if (sheet == CaptureSheet.TASK) data.tasks.firstOrNull { it.id == id } else null
    val editingWatch = if (sheet == CaptureSheet.WATCH) data.watchItems.firstOrNull { it.id == id } else null
    val editingDebt = if (sheet == CaptureSheet.DEBT) data.debts.firstOrNull { it.id == id } else null
    // Item deleted while its sheet was open (or a restored id that no longer exists): close it.
    val missing = data.loaded && id != null && editingTask == null && editingWatch == null && editingDebt == null
    LaunchedEffect(missing) {
        if (missing) state.close()
    }
    // While the edited item is loading, no sheet: an empty "new item" one must not take its place.

    when (sheet) {
        null -> Unit
        CaptureSheet.MENU -> QuickCaptureSheet(
            onDismiss = state::close,
            onNewNote = onNewNote,
            onNewLink = onNewLink,
            onNewTask = state::newTask,
            onNewReminder = onNewReminder,
            onNewDate = onNewDate,
            onNewList = state::newList,
            onNewWatch = state::newWatch,
            onNewDebt = state::newDebt,
        )
        CaptureSheet.TASK -> if (id == null || editingTask != null) {
            TaskEditorSheet(
                editingTask = editingTask,
                availableTags = data.tags,
                onDismiss = state::close,
                onSave = { savedId, title, note, important, tags ->
                    vm.saveTask(savedId, title, note, important, tags)
                    state.close()
                },
                onDelete = { deletedId ->
                    vm.deleteTask(deletedId)
                    state.close()
                },
            )
        }
        CaptureSheet.LIST -> ListEditorDialog(
            initial = null,
            onDismiss = state::close,
            onSave = { name, emoji, pinned ->
                state.close()
                vm.createList(name, emoji, pinned, onOpenList)
            },
        )
        // Keyed by item: the tags of one item can never open the sheet of another.
        CaptureSheet.WATCH -> key(id) {
            var itemTags by remember { mutableStateOf(if (id == null) emptyList<String>() else null) }
            LaunchedEffect(Unit) {
                if (id != null) itemTags = vm.watchTags(id)
            }
            val initialTags = itemTags
            if (initialTags != null && (id == null || editingWatch != null)) {
                WatchEditorSheet(
                    editingItem = editingWatch,
                    initialTags = initialTags,
                    availableTags = data.tags,
                    onDismiss = state::close,
                    onSave = { savedId, title, kind, note, tags ->
                        vm.saveWatchItem(savedId, title, kind, note, tags)
                        state.close()
                    },
                    onDelete = { deletedId ->
                        vm.deleteWatchItem(deletedId)
                        state.close()
                    },
                )
            }
        }
        CaptureSheet.DEBT -> if (id == null || editingDebt != null) {
            DebtEditorSheet(
                editingDebt = editingDebt,
                knownPeople = data.knownPeople,
                today = container.logicalDay.today(),
                onDismiss = state::close,
                onSave = { savedId, direction, person, cents, description, day ->
                    vm.saveDebt(savedId, direction, person, cents, description, day)
                    state.close()
                },
                onDelete = { deletedId ->
                    vm.deleteDebt(deletedId)
                    state.close()
                },
            )
        }
    }
}
