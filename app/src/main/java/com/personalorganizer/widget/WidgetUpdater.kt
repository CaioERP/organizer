package com.personalorganizer.widget

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.glance.appwidget.updateAll
import com.personalorganizer.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

object WidgetUpdater {
    private val suppressNextTrigger = AtomicBoolean(false)

    internal fun markActionWrite() {
        suppressNextTrigger.set(true)
    }

    internal fun consumeSuppressedTrigger(): Boolean =
        suppressNextTrigger.getAndSet(false)

    internal fun clearSuppressedTrigger() {
        suppressNextTrigger.set(false)
    }

    @VisibleForTesting
    @Volatile
    internal var onUpdateAllForTest: ((Context) -> Unit)? = null

    suspend fun updateAll(context: Context) {
        onUpdateAllForTest?.invoke(context)
        CheckInWidget().updateAll(context)
        CounterWidget().updateAll(context)
        YesNoWidget().updateAll(context)
        QuickCaptureWidget().updateAll(context)
        WorkoutWidget().updateAll(context)
    }
}

private data class ActiveWorkoutKey(val id: Long, val name: String, val startedAt: Long)

private data class SuggestedWorkoutKey(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val lastDoneDay: LocalDate?,
)

@OptIn(FlowPreview::class)
fun widgetRefreshTriggers(container: AppContainer): Flow<Unit> {
    val checkInAndSettings = merge(
        container.db.entries().observeAll().drop(1).map { },
        container.db.days().observeAll().drop(1).map { },
        container.db.categories().observeAll().drop(1).map { },
        container.settings.settings
            .map { it.onboardingDone to it.theme }
            .distinctUntilChanged()
            .drop(1)
            .map { },
    )
        .debounce(500)
        .filter { !WidgetUpdater.consumeSuppressedTrigger() }

    val workouts = merge(
        activeWorkoutTrigger(container),
        workoutSummariesTrigger(container),
    )
        .debounce(500)

    return merge(checkInAndSettings, workouts)
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun activeWorkoutTrigger(container: AppContainer): Flow<Unit> =
    container.sessions.observeActiveId()
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(null)
            } else {
                container.sessions.observeSession(id).map { session ->
                    session?.takeIf { it.endedAt == null }
                        ?.let { ActiveWorkoutKey(it.id, it.name, it.startedAt) }
                }
            }
        }
        .distinctUntilChanged()
        .drop(1)
        .map { }

private fun workoutSummariesTrigger(container: AppContainer): Flow<Unit> =
    container.workouts.observeSummaries()
        .map { summaries ->
            summaries.firstOrNull { it.exerciseCount > 0 && it.suggested }
                ?.let { SuggestedWorkoutKey(it.id, it.name, it.exerciseCount, it.lastDoneDay) }
        }
        .distinctUntilChanged()
        .drop(1)
        .map { }
