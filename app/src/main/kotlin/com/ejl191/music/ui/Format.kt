package com.ejl191.music.ui

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.ejl191.music.core.By
import com.ejl191.music.core.Order
import com.ejl191.music.core.Row
import com.ejl191.music.core.Shelf
import com.ejl191.music.core.Sort
import com.ejl191.music.core.Step
import com.ejl191.music.core.Bucket
import com.ejl191.music.plays
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val DayOnly = DateTimeFormatter.ofPattern("MMM d")
private val DayYear = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val MonthYear = DateTimeFormatter.ofPattern("MMMM yyyy")
private val Weekday = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy")

/** Dates and times as the phone's owner writes them. */
class Clock(private val today: LocalDate, twentyFour: Boolean, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val time = DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm a")
    private val hour = DateTimeFormatter.ofPattern(if (twentyFour) "HH:00" else "h a")
    private fun at(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(zone)
    fun day(seconds: Long): String = day(at(seconds).toLocalDate())
    fun day(date: LocalDate): String = when {
        date == today -> "Today"
        date == today.minusDays(1) -> "Yesterday"
        date.year == today.year -> date.format(DayOnly)
        else -> date.format(DayYear)
    }
    fun time(seconds: Long): String = at(seconds).format(time)
    fun hour(h: Int): String = java.time.LocalTime.of(h, 0).format(hour)
    fun month(seconds: Long): String = at(seconds).format(MonthYear)
    fun full(b: Bucket, step: Step): String = when (step) {
        Step.DAY -> b.from.format(Weekday)
        Step.WEEK -> "${b.from.format(DayOnly)} to ${b.to.format(DayYear)}"
        Step.MONTH -> b.from.format(MonthYear)
        Step.YEAR -> "${b.from.year}"
    }
}

@Composable
fun rememberClock(today: LocalDate): Clock {
    val context = LocalContext.current
    return remember(today) { Clock(today, DateFormat.is24HourFormat(context)) }
}

fun number(n: Int): String = "%,d".format(n)

/** A song's length, such as 3:07. */
fun length(ms: Int): String = (ms / 1000.0).roundToInt().let { s -> if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** Time spent listening. */
fun spent(ms: Long): String {
    val minutes = (ms / 60_000.0).roundToLong()
    return when {
        minutes < 1 -> "Under a minute"
        minutes < 60 -> "$minutes min"
        minutes < 600 && minutes % 60 != 0L -> "${minutes / 60} hr ${minutes % 60} min"
        else -> "%,d hr".format((minutes / 60.0).roundToLong())
    }
}

/** Listening time that owns up to songs whose length nobody knows. */
fun spent(ms: Long, unknown: Int, plays: Int): String = when {
    plays > 0 && unknown == plays -> "Not known yet"
    unknown * 100L > plays -> "At least ${spent(ms).replaceFirstChar(Char::lowercase)}"
    else -> spent(ms)
}

/** The number at the right of a line, which follows what the list is sorted by. */
fun Row.figure(sort: Sort, clock: Clock): String = when (sort) {
    Sort.LAST, Sort.DATE -> clock.day(last)
    Sort.FIRST -> clock.day(first)
    Sort.LISTENED -> if (listenedMs == 0L) "Not known" else spent(listenedMs)
    Sort.LENGTH -> if (entry.lengthMs == 0) "Not known" else length(entry.lengthMs)
    Sort.SONGS -> if (songs == 1) "1 song" else "${number(songs)} songs"
    else -> plays(plays)
}

private val FIGURES = setOf(Sort.PLAYS, Sort.LAST, Sort.FIRST, Sort.LISTENED, Sort.LENGTH, Sort.SONGS)
/** Everything at the right of a line: what the list is sorted by that the line does not show already, and always the plays. */
fun Row.figures(order: Order, clock: Clock): List<String> {
    val asked = order.by.map { it.sort }
    val numbers = (asked.filter { it in FIGURES } + Sort.PLAYS).distinct().map { figure(it, clock) }
    val genre = if (Sort.GENRE in asked && (entry.shelf == Shelf.SONGS || entry.shelf == Shelf.ALBUMS)) entry.genres.firstOrNull()?.let(::genreName) ?: "No genre" else null
    return (listOf(numbers.first(), genre) + numbers.drop(1)).filterNotNull().take(3)
}

private fun By.direction() = if (down) sort.falling else sort.up
/** Such as "A to Z" or "newest first", to stand in the middle of a sentence. */
private fun midway(words: String) = if (words[1] == ' ') words else words.replaceFirstChar(Char::lowercase)
/** Such as "Artist, A to Z" or "Artist, then total plays". [full] gives every direction. */
fun Order.words(full: Boolean = by.size == 1): String = by.withIndex().joinToString(", then ") { (i, b) -> (if (i == 0) b.sort.label else midway(b.sort.label)) + if (full) ", ${midway(b.direction())}" else "" }

/** The smaller words under a name. */
fun Row.detail(): String? = when (entry.shelf) {
    Shelf.SONGS -> listOfNotNull(entry.artist, entry.album).joinToString(" · ")
    Shelf.ALBUMS -> entry.artist
    Shelf.ARTISTS -> entry.genres.joinToString(", ").ifEmpty { null }
    Shelf.GENRES -> null
}

/** Genres are written in small letters, so give each a capital where it stands alone. */
fun genreName(name: String) = name.replaceFirstChar(Char::uppercase)
fun Row.name() = if (entry.shelf == Shelf.GENRES) genreName(entry.name) else entry.name
