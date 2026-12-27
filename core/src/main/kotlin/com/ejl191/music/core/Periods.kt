package com.ejl191.music.core

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A stretch of time to look at. */
@Serializable
sealed interface Period {
    /** First and last day, both included. Null means no limit. */
    fun days(today: LocalDate): Pair<LocalDate?, LocalDate?>
    val label: String

    @Serializable data object All : Period {
        override fun days(today: LocalDate) = null to null
        override val label get() = "All time"
    }
    /** The last [days] days, today included. */
    @Serializable data class Past(val days: Int) : Period {
        override fun days(today: LocalDate) = today.minusDays(days - 1L) to today
        override val label get() = if (days == 365) "Past year" else "Past $days days"
    }
    @Serializable data class Year(val year: Int) : Period {
        override fun days(today: LocalDate) = LocalDate.of(year, 1, 1) to LocalDate.of(year, 12, 31)
        override val label get() = "$year"
    }
    /** Dates the person picked. Either may be left open. */
    @Serializable data class Between(val from: String?, val to: String?) : Period {
        override fun days(today: LocalDate) = from?.let(LocalDate::parse) to to?.let(LocalDate::parse)
        override val label get() = when {
            from != null && to != null -> "${show(from)} to ${show(to)}"
            from != null -> "Since ${show(from)}"
            to != null -> "Until ${show(to)}"
            else -> "All time"
        }
        private fun show(date: String) = LocalDate.parse(date).format(DAY)
    }

    /** In seconds since 1970: the start, and the first moment after the end. */
    fun seconds(today: LocalDate, zone: ZoneId): Pair<Long, Long> = days(today).let { (from, to) ->
        (from?.atStartOfDay(zone)?.toEpochSecond() ?: Long.MIN_VALUE) to (to?.plusDays(1)?.atStartOfDay(zone)?.toEpochSecond() ?: Long.MAX_VALUE)
    }

    private companion object { val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy") }
}

/** Converts many times in ascending order to local time, asking for the zone's rules only when the clocks change. */
internal class LocalClock(zone: ZoneId) {
    private val rules = zone.rules
    private var offset = 0L
    private var from = 1L
    private var until = 0L
    /** Seconds since 1970 as a local clock would show them. */
    fun local(time: Long): Long {
        if (time < from || time >= until) {
            val at = Instant.ofEpochSecond(time)
            offset = rules.getOffset(at).totalSeconds.toLong()
            from = time
            until = rules.nextTransition(at)?.toEpochSecond() ?: Long.MAX_VALUE
        }
        return time + offset
    }
}
