package com.kzhechev.locauto.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.kzhechev.locauto.data.db.LocAutoDatabase
import com.kzhechev.locauto.reminders.ReminderScheduler
import com.kzhechev.locauto.reminders.WorkReminderScheduler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    abstract fun reminderScheduler(impl: WorkReminderScheduler): ReminderScheduler

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): LocAutoDatabase =
            Room.databaseBuilder(context, LocAutoDatabase::class.java, LocAutoDatabase.NAME)
                .addMigrations(*LocAutoDatabase.MIGRATIONS)
                .build()

        @Provides fun vehicleDao(db: LocAutoDatabase) = db.vehicleDao()
        @Provides fun entryDao(db: LocAutoDatabase) = db.entryDao()
        @Provides fun tireSetDao(db: LocAutoDatabase) = db.tireSetDao()
        @Provides fun reminderDao(db: LocAutoDatabase) = db.reminderDao()
        @Provides fun obdDao(db: LocAutoDatabase) = db.obdDao()

        @Provides
        @Singleton
        fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            ) { context.preferencesDataStoreFile("settings") }
    }
}
