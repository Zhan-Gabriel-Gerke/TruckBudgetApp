package com.truckbudget.app.time

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformLatest

/** The person's local "today", as a stream that moves on at midnight. */
fun interface LocalDays {
    fun today(): Flow<LocalDate>
}

/**
 * Emits today's date from [clock] now, again at each following local midnight, and again
 * whenever [changes] fires (the device's time, date or zone was changed). Repeats are dropped.
 */
class SystemLocalDays(
    private val clock: Clock,
    private val changes: Flow<Unit>,
) : LocalDays {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun today(): Flow<LocalDate> = merge(flowOf(Unit), changes)
        .transformLatest {
            while (true) {
                val now = ZonedDateTime.now(clock)
                emit(now.toLocalDate())
                val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                // A millisecond past midnight, so the next reading is on the new day.
                delay(Duration.between(now, nextMidnight).toMillis() + 1)
            }
        }
        .distinctUntilChanged()
}

/** Fires when the device's clock, date or time zone is changed by the person or the network. */
fun timeChangeBroadcasts(context: Context): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    val filter = IntentFilter().apply {
        addAction(Intent.ACTION_TIME_CHANGED)
        addAction(Intent.ACTION_TIMEZONE_CHANGED)
        addAction(Intent.ACTION_DATE_CHANGED)
    }
    // System broadcasts still reach a receiver that is not exported to other apps.
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    awaitClose { context.unregisterReceiver(receiver) }
}
