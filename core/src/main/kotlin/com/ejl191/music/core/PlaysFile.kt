package com.ejl191.music.core

import java.io.BufferedReader
import java.io.InputStream
import java.io.Reader
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.Locale

/** Something the person can act on. Shown as it is. */
class UnreadableFile(message: String) : Exception(message)

/**
 * Reads and writes CSV files of plays. Made for the export at lastfm.ghan.nl, whose columns are
 * uts, utc_time, artist, artist_mbid, album, album_mbid, track, track_mbid. Columns are found by name, so similar files work too.
 */
object PlaysFile {
    /** Rows that could not be used: [undated] have no date, and [broken] lack a song or an artist. */
    data class Result(val plays: Int, val undated: Int, val broken: Int)

    private val COLUMNS = mapOf(
        "seconds" to listOf("uts", "timestamp", "unix", "unixtime", "epoch"),
        "date" to listOf("utctime", "date", "datetime", "time", "playedat", "utc"),
        "artist" to listOf("artist", "artistname"),
        "artistId" to listOf("artistmbid", "artistid"),
        "album" to listOf("album", "albumname", "release"),
        "title" to listOf("track", "trackname", "title", "song", "songname", "name"),
        "titleId" to listOf("trackmbid", "recordingmbid"),
        "listened" to listOf("listenedms", "msplayed"),
        "length" to listOf("lengthms", "durationms"),
        "app" to listOf("app"),
    )
    private const val WRONG = "This file does not look like a list of plays. On the export page, choose Scrobbles as the type and CSV as the format."

    /** Hands every play to [each] in file order. [name] is the file's name, which tells loved songs from plays. */
    fun read(input: InputStream, name: String?, each: (Play) -> Unit): Result {
        // The export of loved songs has the same columns, but its dates say when a song was loved, not when it was played.
        if (name != null && name.startsWith("lovedtracks", ignoreCase = true)) throw UnreadableFile("This file lists the songs you loved, not what you played. On the export page, choose Scrobbles as the type.")
        val reader = input.bufferedReader()
        val sample = reader.peek(4096)
        when {
            sample.isBlank() -> throw UnreadableFile("This file is empty.")
            sample.startsWith("PK") -> throw UnreadableFile("This is a zip file. Open it first, then choose the CSV file inside.")
            sample.trimStart('\uFEFF', ' ', '\n', '\r')[0] in "{[<" -> throw UnreadableFile("This is not a CSV file. On the export page, choose CSV as the format.")
        }
        val rows = Rows(reader, separator(sample))
        val first = rows.next() ?: throw UnreadableFile("This file is empty.")
        val names = first.map { it.trim('\uFEFF', ' ').lowercase(Locale.ROOT).filter(Char::isLetterOrDigit) }
        val found = COLUMNS.mapValues { (_, aliases) -> aliases.firstNotNullOfOrNull { a -> names.indexOf(a).takeIf { it >= 0 } } ?: -1 }
        val at: Map<String, Int>
        var row: List<String>?
        if (found.getValue("artist") >= 0 && found.getValue("title") >= 0 && (found.getValue("seconds") >= 0 || found.getValue("date") >= 0)) {
            at = found
            row = rows.next()
        } else if (first.size == 4 && seconds(first[3]) != null) { // Another common export has no header: artist, album, song, date.
            at = COLUMNS.mapValues { -1 } + mapOf("artist" to 0, "album" to 1, "title" to 2, "date" to 3)
            row = first
        } else throw UnreadableFile(WRONG)

        var plays = 0
        var undated = 0
        var broken = 0
        while (row != null) {
            val r = row
            fun cell(column: String) = r.getOrNull(at.getValue(column))?.trim()?.ifEmpty { null }
            val title = cell("title")
            val artist = cell("artist")
            // A spreadsheet can turn the seconds into something like 1.7E+09, which is no longer exact. The date is then better.
            val time = cell("seconds")?.toLongOrNull()?.let { if (it > 100_000_000_000) it / 1000 else it }?.takeIf { it > EARLIEST } ?: cell("date")?.let(::seconds)
            when {
                r.size == 1 && r[0].isBlank() -> Unit
                title == null || artist == null -> broken++
                time == null || time <= EARLIEST -> undated++
                else -> {
                    each(Play(time, Track(title, artist, cell("album"), cell("titleId"), cell("artistId")), cell("listened")?.toIntOrNull(), cell("length")?.toIntOrNull(), cell("app")))
                    plays++
                }
            }
            row = rows.next()
        }
        if (plays == 0) throw UnreadableFile(if (undated > 0) "None of the plays in this file has a date, so they cannot be added." else WRONG)
        return Result(plays, undated, broken)
    }

    /** last.fm began in 2002. Plays sent by a device with no clock are dated 1970. */
    private const val EARLIEST = 1_000_000_000L

    private val DATES = listOf("d MMM yyyy[,] HH:mm[:ss]", "yyyy-MM-dd[ ]['T']HH:mm[:ss][X]", "M/d/yyyy H:mm[:ss]").map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }
    private fun seconds(text: String): Long? = DATES.firstNotNullOfOrNull { f ->
        runCatching { f.parse(text.trim()).let { p -> if (p.isSupported(ChronoField.INSTANT_SECONDS)) Instant.from(p).epochSecond else LocalDateTime.from(p).toEpochSecond(ZoneOffset.UTC) } }.getOrNull()
    }

    private fun BufferedReader.peek(count: Int): String {
        mark(count + 1)
        val buffer = CharArray(count)
        var filled = 0
        while (filled < count) filled += read(buffer, filled, count - filled).also { if (it < 0) { reset(); return String(buffer, 0, filled) } }
        reset()
        return String(buffer, 0, filled)
    }

    /** Spreadsheets in some countries save with semicolons. */
    private fun separator(sample: String): Char = sample.lineSequence().first { it.isNotBlank() }.let { line -> listOf(',', ';', '\t').maxBy { c -> line.count { it == c } } }

    /** Splits a file into rows and cells. Quoted cells may hold separators, line breaks and doubled quotes. */
    private class Rows(private val reader: Reader, private val separator: Char) {
        private var held = -2
        private fun read() = if (held != -2) held.also { held = -2 } else reader.read()

        fun next(): List<String>? {
            var c = read()
            if (c < 0) return null
            val row = ArrayList<String>(10)
            val cell = StringBuilder()
            while (true) {
                if (c == '"'.code && cell.isBlank()) {
                    cell.clear()
                    while (true) {
                        c = read()
                        if (c < 0) break
                        if (c == '"'.code) { c = read(); if (c != '"'.code) break }
                        cell.append(c.toChar())
                    }
                    while (c >= 0 && c != separator.code && c != '\n'.code && c != '\r'.code) { cell.append(c.toChar()); c = read() }
                } else if (c >= 0 && c != separator.code && c != '\n'.code && c != '\r'.code) { cell.append(c.toChar()); c = read(); continue }
                row += cell.toString()
                cell.clear()
                if (c != separator.code) break
                c = read()
            }
            if (c == '\r'.code) held = read().let { if (it == '\n'.code) -2 else it }
            return row
        }
    }

    const val HEADER = "uts,utc_time,artist,artist_mbid,album,album_mbid,track,track_mbid,listened_ms,length_ms,app\r\n"
    private val STAMP = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH)

    /** One row in the same layout as the export, plus what only the phone knows. [read] understands it. */
    fun row(p: Play): String = listOf(
        "${p.time}", LocalDateTime.ofEpochSecond(p.time, 0, ZoneOffset.UTC).format(STAMP), p.track.artist, p.track.artistId, p.track.album, null, p.track.title, p.track.titleId, p.listenedMs?.toString(), p.lengthMs?.toString(), p.app,
    ).joinToString(",", postfix = "\r\n") { "\"${it.orEmpty().replace("\"", "\"\"")}\"" }
}
