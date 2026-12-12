package com.truckbudget.app.di

import android.content.Context
import com.truckbudget.app.time.LocalDays
import com.truckbudget.app.time.SystemLocalDays
import com.truckbudget.app.time.SystemZoneClock
import com.truckbudget.app.time.timeChangeBroadcasts
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object TimeModule {

    /**
     * A single injectable clock keeps time-dependent logic testable. Its instant is UTC (used for
     * `created_at_utc`); its zone is the device's, read on every call, so `LocalDate.now(clock)`
     * is the person's local "today" for accounting dates even after a zone change.
     */
    @Provides
    @Singleton
    fun provideClock(): Clock = SystemZoneClock()

    /** "Today", moving on at local midnight and when the device's time or zone changes. */
    @Provides
    @Singleton
    fun provideLocalDays(clock: Clock, @ApplicationContext context: Context): LocalDays =
        SystemLocalDays(clock, timeChangeBroadcasts(context))
}
