package com.ejl191.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.music.core.Row
import com.ejl191.music.core.Step
import com.ejl191.music.core.Summary
import com.ejl191.music.plays
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.Row as Across

/**
 * Plays as bars from zero, with the tallest one labeled. Tap or slide across to read any bar. [marks] are the labels under the
 * chart, by bar. [read] names a bar in full.
 */
@Composable
fun Bars(values: List<Int>, marks: Map<Int, String>, summary: String, height: Int = 160, read: (Int) -> String) {
    var picked by remember(values) { mutableStateOf<Int?>(null) }
    val on = picked?.takeIf { it in values.indices }
    Text(if (on == null) summary else "${read(on)}: ${plays(values[on])}", Modifier.heightIn(min = 42.dp), style = MaterialTheme.typography.bodyMedium, minLines = 2)
    val top = values.maxOrNull() ?: 0
    if (top == 0) return
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.bodySmall.copy(color = Deco.Muted)
    fun at(x: Float, width: Int) = (x / width * values.size).toInt().coerceIn(0, values.lastIndex)
    Canvas(
        Modifier.fillMaxWidth().height(height.dp).padding(top = 4.dp).semantics { contentDescription = "Bar chart. $summary" }
            .pointerInput(values) { detectTapGestures { o -> at(o.x, size.width).let { picked = if (picked == it) null else it } } }
            .pointerInput(values) { detectHorizontalDragGestures { change, _ -> change.consume(); picked = at(change.position.x, size.width) } },
    ) {
        val most = measurer.measure(number(top), label)
        val head = most.size.height + 4.dp.toPx()
        val base = size.height - most.size.height - 6.dp.toPx()
        val slot = size.width / values.size
        val width = (slot - 2.dp.toPx()).coerceIn(1.5f.dp.toPx(), 22.dp.toPx())
        val corner = CornerRadius(minOf(4.dp.toPx(), width / 2))
        if (on != null) drawRect(Deco.Line.copy(alpha = 0.3f), Offset(slot * on, head), Size(slot, base - head))
        values.forEachIndexed { i, v ->
            if (v == 0) return@forEachIndexed
            val center = slot * (i + 0.5f)
            val y = minOf(base - v.toFloat() / top * (base - head), base - 2.dp.toPx())
            drawPath(Path().apply { addRoundRect(RoundRect(Rect(center - width / 2, y, center + width / 2, base), topLeft = corner, topRight = corner)) }, if (on == null || on == i) Deco.Accent else Deco.Accent.copy(alpha = 0.55f))
        }
        drawLine(Deco.Line, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
        val peak = values.indexOf(top)
        drawText(most, topLeft = Offset((slot * (peak + 0.5f) - most.size.width / 2f).coerceIn(0f, size.width - most.size.width), 0f))
        var free = 0f // Labels that would touch the one before are left out.
        marks.toSortedMap().forEach { (i, words) ->
            val text = measurer.measure(words, label)
            val x = (slot * (i + 0.5f) - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
            if (x >= free) { drawText(text, topLeft = Offset(x, base + 6.dp.toPx())); free = x + text.size.width + 8.dp.toPx() }
        }
    }
}

private val Day = DateTimeFormatter.ofPattern("MMM d")
private val Month = DateTimeFormatter.ofPattern("MMM yyyy")

/** Plays per day, week, month or year, whichever suits the time covered. */
@Composable
fun PlaysChart(s: Summary, clock: Clock) {
    val each = when (s.step) { Step.DAY -> "day"; Step.WEEK -> "week"; Step.MONTH -> "month"; Step.YEAR -> "year" }
    val values = remember(s) { s.buckets.map { it.plays } }
    val peak = values.indices.maxByOrNull { values[it] }
    val marks = remember(s) {
        val last = s.buckets.lastIndex
        val at = if (s.step == Step.YEAR) s.buckets.indices.toList() else listOf(0, last / 2, last).distinct()
        at.associateWith { i -> s.buckets[i].from.let { d -> when (s.step) { Step.YEAR -> "${d.year}"; Step.MONTH -> d.format(Month); else -> d.format(Day) } } }
    }
    Bars(values, marks, if (peak == null || values[peak] == 0) "No plays in this time." else "Plays each $each. The most were ${number(values[peak])}, ${if (s.step == Step.DAY) "on" else if (s.step == Step.WEEK) "from" else "in"} ${clock.full(s.buckets[peak], s.step)}.") { clock.full(s.buckets[it], s.step) }
}

@Composable
fun HoursChart(hours: IntArray, clock: Clock) {
    val total = hours.sum()
    // The busiest three hours in a row, which says more than one hour alone. Midnight does not break it.
    val start = (0..23).maxBy { h -> (0..2).sumOf { hours[(h + it) % 24] } }
    val share = if (total == 0) 0 else (0..2).sumOf { hours[(start + it) % 24] } * 100 / total
    Bars(hours.toList(), listOf(0, 6, 12, 18, 23).associateWith(clock::hour), "Busiest from ${clock.hour(start)} to ${clock.hour((start + 3) % 24)}, with $share% of plays.", 130) { "${clock.hour(it)} to ${clock.hour((it + 1) % 24)}" }
}

private val Weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

@Composable
fun WeekdaysChart(days: IntArray) = Bars(days.toList(), Weekdays.indices.associateWith { Weekdays[it].take(3) }, "Most on ${Weekdays[days.indices.maxBy { days[it] }]}s.", 130) { "${Weekdays[it]}s" }

/** A short ranked list. Each bar's length is its share of the first one's plays. */
@Composable
fun Ranked(rows: List<Row>, onAll: (() -> Unit)?, onOpen: (Row) -> Unit) {
    val most = rows.maxOfOrNull { it.plays } ?: return
    rows.forEachIndexed { i, r ->
        Column(Modifier.fillMaxWidth().clickable { onOpen(r) }.padding(vertical = 7.dp)) {
            Across(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", Modifier.width(24.dp), style = MaterialTheme.typography.titleMedium, color = Deco.Accent)
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(r.name(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    r.entry.artist?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Text(number(r.plays), Modifier.semantics { contentDescription = plays(r.plays) }, style = MaterialTheme.typography.bodyMedium)
            }
            Canvas(Modifier.padding(start = 24.dp, top = 5.dp).fillMaxWidth().height(4.dp)) {
                drawRoundRect(Deco.Accent, size = Size((size.width * r.plays / most).coerceAtLeast(size.height), size.height), cornerRadius = CornerRadius(size.height / 2))
            }
        }
    }
    if (onAll != null) TextButton(onAll) { Text("See all") }
}
