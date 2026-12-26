package com.personalorganizer.ui.lock

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.core.lock.AppLockController
import com.personalorganizer.core.lock.WorkoutPass
import com.personalorganizer.feature.training.exercises.ExerciseListScreen
import com.personalorganizer.feature.training.exercises.ExercisePick
import com.personalorganizer.feature.training.session.SessionScreen
import com.personalorganizer.feature.training.session.WorkoutSummaryScreen
import com.personalorganizer.ui.nav.RouteFrame
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STALE_CHECK_MS = 60_000L
private const val SESSION_STATE_KEY = "session"

private sealed interface LockedRoute {
    data object Session : LockedRoute
    data class AddExercise(val visitId: Int) : LockedRoute
    data class SwapExercise(val sessionExerciseId: Long, val visitId: Int) : LockedRoute

    companion object {
        val Saver = listSaver<LockedRoute, Any>(
            save = { route ->
                when (route) {
                    Session -> listOf(0)
                    is AddExercise -> listOf(1, route.visitId)
                    is SwapExercise -> listOf(2, route.sessionExerciseId, route.visitId)
                }
            },
            restore = { saved ->
                when (saved.firstOrNull() as? Int) {
                    1 -> AddExercise(saved[1] as Int)
                    2 -> SwapExercise(saved[1] as Long, saved[2] as Int)
                    else -> Session
                }
            },
        )
    }
}

private class LockedHostStoreOwner : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private val pickerStores = mutableMapOf<Int, ViewModelStore>()
    private var watchedAppLock: AppLockController? = null
    private var finishingId: Long? = null

    fun setFinishing(workoutPass: WorkoutPass, sessionId: Long, active: Boolean) {
        finishingId = if (active) sessionId else finishingId.takeIf { it != sessionId }
        workoutPass.setFinishing(sessionId, active)
    }

    /** Se autenticar durante a rotação, o host não volta a montar e precisa soltar o passe aqui. */
    fun watchLock(container: AppContainer) {
        if (watchedAppLock === container.appLock) return
        watchedAppLock = container.appLock
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            var wasLocked = container.appLock.locked.value
            container.appLock.locked.collect { isLocked ->
                if (wasLocked && !isLocked) {
                    finishingId?.let { id ->
                        finishingId = null
                        container.workoutPass.setFinishing(id, false)
                    }
                }
                wasLocked = isLocked
            }
        }
    }

    fun pickerOwner(visitId: Int): ViewModelStoreOwner {
        val store = pickerStores.getOrPut(visitId) { ViewModelStore() }
        return object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }

    fun clearPickerStore(visitId: Int) {
        pickerStores.remove(visitId)?.clear()
    }

    fun clearStore() {
        viewModelStore.clear()
        pickerStores.values.forEach { it.clear() }
        pickerStores.clear()
    }

    override fun onCleared() {
        clearStore()
    }

    companion object {
        val Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = LockedHostStoreOwner() as T
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Dá a cada abertura da escolha de exercício a própria loja de ViewModels: limpa ao sair da rota
 * (depois que a gravação já terminou) e mantida se a Activity girar com a escolha aberta.
 */
@Composable
private fun PickerStoreScope(
    hostOwner: LockedHostStoreOwner,
    visitId: Int,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val pickerOwner = remember(hostOwner, visitId) { hostOwner.pickerOwner(visitId) }
    DisposableEffect(hostOwner, visitId) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                hostOwner.clearPickerStore(visitId)
            }
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides pickerOwner) {
        content()
    }
}

/** Treino, escolha de exercício e resumo, sem `AppNav`. Qualquer outra saída chama [onLeave]. */
@Composable
fun LockedWorkoutHost(
    pass: WorkoutPass.Pass,
    container: AppContainer,
    onLeave: () -> Unit,
    onDiscard: (sessionId: Long) -> Unit,
) {
    val parentOwner = checkNotNull(LocalViewModelStoreOwner.current)
    val hostOwner: LockedHostStoreOwner = viewModel(
        viewModelStoreOwner = parentOwner,
        factory = LockedHostStoreOwner.Factory,
    )
    val context = LocalContext.current

    LaunchedEffect(hostOwner, container) {
        hostOwner.watchLock(container)
    }

    // Declarado antes do filho: no onDispose, os filhos (vm.flush) rodam primeiro e depois a loja é limpa.
    DisposableEffect(hostOwner) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                hostOwner.clearStore()
            }
        }
    }

    // O treino pode passar das 4 h com a tela aberta, inclusive na escolha de exercício: o passe é reavaliado aqui.
    LaunchedEffect(pass) {
        if (pass is WorkoutPass.Pass.Session) {
            while (true) {
                delay(STALE_CHECK_MS)
                container.workoutPass.refresh()
            }
        }
    }

    // Ir à escolha de exercício e voltar mantém a posição da lista do treino.
    val sessionStateHolder = rememberSaveableStateHolder()

    var route by rememberSaveable(pass, stateSaver = LockedRoute.Saver) {
        mutableStateOf(LockedRoute.Session)
    }
    var nextVisitId by rememberSaveable(pass) { mutableIntStateOf(1) }
    var skippedSets by rememberSaveable { mutableIntStateOf(0) }

    CompositionLocalProvider(LocalViewModelStoreOwner provides hostOwner) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            RouteFrame(fullWidth = false) {
                when (pass) {
                    WorkoutPass.Pass.Loading, WorkoutPass.Pass.None -> Unit
                    is WorkoutPass.Pass.Session -> {
                        when (val current = route) {
                            LockedRoute.Session -> sessionStateHolder.SaveableStateProvider(SESSION_STATE_KEY) {
                                BackHandler(onBack = onLeave)
                                SessionScreen(
                                    sessionId = pass.id,
                                    container = container,
                                    onBack = onLeave,
                                    onFinished = { finishedId, skipped ->
                                        skippedSets = skipped
                                        container.workoutPass.showSummary(finishedId)
                                    },
                                    onDiscard = onLeave,
                                    onAddExercise = { route = LockedRoute.AddExercise(nextVisitId++) },
                                    onSwapExercise = { sessionExerciseId ->
                                        route = LockedRoute.SwapExercise(sessionExerciseId, nextVisitId++)
                                    },
                                    openDiscard = false,
                                    onDiscardRequest = { onDiscard(pass.id) },
                                    onFinishingChange = { active ->
                                        hostOwner.setFinishing(container.workoutPass, pass.id, active)
                                    },
                                )
                            }
                            is LockedRoute.AddExercise -> {
                                PickerStoreScope(hostOwner = hostOwner, visitId = current.visitId) {
                                    BackHandler { route = LockedRoute.Session }
                                    ExerciseListScreen(
                                        container = container,
                                        pick = ExercisePick.ForSession(pass.id),
                                        onBack = { route = LockedRoute.Session },
                                        onEdit = {},
                                        onCreate = null,
                                    )
                                }
                            }
                            is LockedRoute.SwapExercise -> {
                                PickerStoreScope(hostOwner = hostOwner, visitId = current.visitId) {
                                    BackHandler { route = LockedRoute.Session }
                                    ExerciseListScreen(
                                        container = container,
                                        pick = ExercisePick.Swap(current.sessionExerciseId),
                                        onBack = { route = LockedRoute.Session },
                                        onEdit = {},
                                        onCreate = null,
                                    )
                                }
                            }
                        }
                    }
                    is WorkoutPass.Pass.Summary -> {
                        WorkoutSummaryScreen(
                            sessionId = pass.id,
                            container = container,
                            skippedSets = skippedSets,
                            onDone = onLeave,
                        )
                    }
                }
            }
        }
    }
}
