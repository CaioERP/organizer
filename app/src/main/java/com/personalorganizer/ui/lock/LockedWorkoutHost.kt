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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalorganizer.AppContainer
import com.personalorganizer.core.lock.WorkoutPass
import com.personalorganizer.feature.training.exercises.ExerciseListScreen
import com.personalorganizer.feature.training.exercises.ExercisePick
import com.personalorganizer.feature.training.session.SessionScreen
import com.personalorganizer.feature.training.session.WorkoutSummaryScreen
import com.personalorganizer.ui.nav.RouteFrame

private sealed interface LockedRoute {
    data object Session : LockedRoute
    data object AddExercise : LockedRoute
    data class SwapExercise(val sessionExerciseId: Long) : LockedRoute

    companion object {
        val Saver = listSaver<LockedRoute, Any>(
            save = { route ->
                when (route) {
                    Session -> listOf(0)
                    AddExercise -> listOf(1)
                    is SwapExercise -> listOf(2, route.sessionExerciseId)
                }
            },
            restore = { saved ->
                when (saved.firstOrNull() as? Int) {
                    1 -> AddExercise
                    2 -> SwapExercise(saved[1] as Long)
                    else -> Session
                }
            },
        )
    }
}

private class LockedHostStoreOwner : ViewModel(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    fun clearStore() {
        viewModelStore.clear()
    }

    override fun onCleared() {
        viewModelStore.clear()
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

/** Treino, escolha de exercício e resumo, sem `AppNav`. Qualquer outra saída chama [onLeave]. */
@Composable
fun LockedWorkoutHost(
    pass: WorkoutPass.Pass,
    container: AppContainer,
    onLeave: () -> Unit,
    onDiscard: () -> Unit,
) {
    val parentOwner = checkNotNull(LocalViewModelStoreOwner.current)
    val hostOwner: LockedHostStoreOwner = viewModel(
        viewModelStoreOwner = parentOwner,
        factory = LockedHostStoreOwner.Factory,
    )
    val context = LocalContext.current

    // Declarado antes do filho: no onDispose, os filhos (vm.flush) rodam primeiro e depois a loja é limpa.
    DisposableEffect(hostOwner) {
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                hostOwner.clearStore()
            }
        }
    }

    var route by rememberSaveable(pass, stateSaver = LockedRoute.Saver) {
        mutableStateOf(LockedRoute.Session)
    }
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
                            LockedRoute.Session -> {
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
                                    onAddExercise = { route = LockedRoute.AddExercise },
                                    onSwapExercise = { sessionExerciseId ->
                                        route = LockedRoute.SwapExercise(sessionExerciseId)
                                    },
                                    openDiscard = false,
                                    onDiscardRequest = onDiscard,
                                    onFinishingChange = { active ->
                                        container.workoutPass.setFinishing(pass.id, active)
                                    },
                                )
                            }
                            LockedRoute.AddExercise -> {
                                BackHandler { route = LockedRoute.Session }
                                ExerciseListScreen(
                                    container = container,
                                    pick = ExercisePick.ForSession(pass.id),
                                    onBack = { route = LockedRoute.Session },
                                    onEdit = {},
                                    onCreate = null,
                                )
                            }
                            is LockedRoute.SwapExercise -> {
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
