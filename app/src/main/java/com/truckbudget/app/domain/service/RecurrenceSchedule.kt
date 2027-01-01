package com.truckbudget.app.domain.service

import com.truckbudget.app.domain.model.RepeatFrequency
import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** The due dates of a repeating entry, as epoch days counted from its anchor date. */
object RecurrenceSchedule {

    /**
     * The first due date after [epochDay], which is not before [anchorEpochDay]. A month too
     * short for the anchor's day uses its last day, without moving the months after it.
     */
    fun nextAfter(frequency: RepeatFrequency, anchorEpochDay: Long, epochDay: Long): Long {
        require(epochDay >= anchorEpochDay) { "$epochDay is before the anchor $anchorEpochDay" }
        return when (frequency) {
            RepeatFrequency.WEEKLY -> epochDay + 7 - (epochDay - anchorEpochDay) % 7
            RepeatFrequency.MONTHLY -> {
                val anchor = LocalDate.ofEpochDay(anchorEpochDay)
                val date = LocalDate.ofEpochDay(epochDay)
                val months = ChronoUnit.MONTHS.between(YearMonth.from(anchor), YearMonth.from(date))
                val inMonth = anchor.plusMonths(months)
                (if (inMonth.isAfter(date)) inMonth else anchor.plusMonths(months + 1)).toEpochDay()
            }
        }
    }

    /** Whether [epochDay] is one of the due dates, the first of which follows the anchor. */
    fun isDueDate(frequency: RepeatFrequency, anchorEpochDay: Long, epochDay: Long): Boolean = try {
        epochDay > anchorEpochDay && nextAfter(frequency, anchorEpochDay, epochDay - 1) == epochDay
    } catch (_: DateTimeException) {
        false
    }
}
