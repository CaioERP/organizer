package com.personalorganizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.repo.CategoryRepository
import com.personalorganizer.data.repo.CheckInRepository
import com.personalorganizer.data.repo.StreakRepository
import com.personalorganizer.data.settings.SettingsRepository
import com.personalorganizer.data.settings.settingsDataStore
import java.time.Clock
import java.time.ZoneId

open class AppContainer(
    context: Context,
    val clock: Clock = Clock.systemDefaultZone(),
    zone: () -> ZoneId = { ZoneId.systemDefault() },
    val db: AppDatabase = AppDatabase.build(context),
    dataStore: DataStore<Preferences> = context.applicationContext.settingsDataStore,
) {
    val logicalDay: LogicalDay = LogicalDay(clock, zone)
    val settings: SettingsRepository = SettingsRepository(dataStore)
    val categories: CategoryRepository = CategoryRepository(db, logicalDay)
    val checkIns: CheckInRepository = CheckInRepository(db, logicalDay, categories, settings)
    val streaks: StreakRepository = StreakRepository(db, logicalDay, categories, settings)
}
