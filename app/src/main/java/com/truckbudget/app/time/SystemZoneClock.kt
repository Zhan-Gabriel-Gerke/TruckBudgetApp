package com.truckbudget.app.time

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * The app's clock. Its instant comes from the system UTC clock; its zone is read from
 * [ZoneId.systemDefault] on every call, so a time-zone change on the device applies to the next
 * `LocalDate.now(clock)` without a restart. ([Clock.systemDefaultZone] fixes the zone it was
 * created with.)
 */
class SystemZoneClock(private val utc: Clock = Clock.systemUTC()) : Clock() {

    override fun getZone(): ZoneId = ZoneId.systemDefault()

    /** A clock fixed to [zone]; only this clock follows the device's zone. */
    override fun withZone(zone: ZoneId): Clock = utc.withZone(zone)

    override fun instant(): Instant = utc.instant()

    override fun millis(): Long = utc.millis()

    override fun equals(other: Any?): Boolean = other is SystemZoneClock && other.utc == utc

    override fun hashCode(): Int = utc.hashCode()

    override fun toString(): String = "SystemZoneClock[$utc]"
}
