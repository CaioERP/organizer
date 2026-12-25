package com.personalorganizer.core.workout

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.SessionRepository
import com.personalorganizer.data.repo.WorkoutCheckIn
import com.personalorganizer.data.settings.SettingsRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope

/** Um [WorkoutRunner] de verdade sobre [sessions], com timer falso e arquivos em [dir]. */
fun testWorkoutRunner(
    db: AppDatabase,
    sessions: SessionRepository,
    logicalDay: LogicalDay,
    dir: File,
    scope: CoroutineScope,
): WorkoutRunner {
    val timer = RestTimer(
        store = RestTimerStore(dir),
        platform = FakeRestTimerPlatform(),
        elapsedRealtime = { 0L },
        bootCount = { 0 },
    )
    val categories = CategoryRepository(db, logicalDay)
    val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "settings.preferences_pb") })
    val checkIns = CheckInRepository(db, logicalDay, categories, SettingsRepository(store))
    return WorkoutRunner(sessions, timer, scope, WorkoutCheckIn(db, checkIns, categories))
}
