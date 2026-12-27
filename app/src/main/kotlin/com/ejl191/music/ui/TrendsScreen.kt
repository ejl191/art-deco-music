package com.ejl191.music.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ejl191.music.Actions
import com.ejl191.music.Page
import com.ejl191.music.Trends
import com.ejl191.music.core.Period
import com.ejl191.music.core.Shelf
import com.ejl191.music.plays
import kotlin.math.roundToInt

/** Charts for one stretch of time. The chips at the top choose it for everything below. */
@Composable
fun TrendsScreen(t: Trends, s: Screen, actions: Actions) = Column(Modifier.fillMaxSize()) {
    val clock = rememberClock(s.today)
    val chosen = s.place.trends
    var exact by rememberSaveable { mutableStateOf(false) }
    val quick = listOf(Period.Past(7) to "7 days", Period.Past(30) to "30 days", Period.Past(90) to "90 days", Period.Past(365) to "Year", Period.All to "All time")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Dates the person picked come first, so that they can be seen.
        val other = quick.none { it.first == chosen }
        if (other) FilterChip(true, { exact = true }, { Text(chosen.label) })
        quick.forEach { (p, label) -> FilterChip(p == chosen, { actions.trends(p) }, { Text(label) }) }
        if (!other) FilterChip(false, { exact = true }, { Text("More dates") })
    }
    if (exact) AlertDialog(
        { exact = false }, { TextButton({ exact = false }) { Text("Done") } }, title = { Text("Dates", style = MaterialTheme.typography.titleMedium) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Periods(chosen, s.library?.years, s.today, actions::trends) } },
        shape = MaterialTheme.shapes.extraSmall, containerColor = Deco.Panel, titleContentColor = Deco.Accent, textContentColor = Deco.Ink,
    )
    key(t.period) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val m = t.summary
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(number(m.plays), style = MaterialTheme.typography.displayMedium)
                Text(if (m.plays == 1) "play" else "plays", style = MaterialTheme.typography.titleMedium, color = Deco.Accent)
                val daily = m.plays.toDouble() / m.days
                Help(if (m.days == 1) t.period.label else "${t.period.label}, about ${if (daily < 9.5) "%.1f".format(daily) else number(daily.roundToInt())} a day", Modifier.padding(top = 2.dp))
            }
            if (m.plays == 0) Help("Nothing was played in this time.", Modifier.fillMaxWidth().padding(vertical = 24.dp)) else {
                Panel("At a Glance") {
                    Facts("Listening time" to spent(m.listenedMs, m.unknown, m.plays), "Songs" to number(m.songs), "Artists" to number(m.artists), "Albums" to number(m.albums), "New artists" to number(m.newArtists).takeIf { t.period != Period.All })
                    if (m.unknown * 100L > m.plays && m.unknown < m.plays) Help("No length is known for ${plays(m.unknown)}, so the true time is longer.", Modifier.padding(top = 10.dp))
                }
                Panel("Plays Over Time") { PlaysChart(m, clock) }
                for (shelf in listOf(Shelf.ARTISTS, Shelf.SONGS, Shelf.ALBUMS, Shelf.GENRES)) {
                    val rows = t.tops[shelf].orEmpty()
                    if (rows.isNotEmpty()) Panel("Top ${shelf.label}") {
                        Ranked(rows, { actions.browse(shelf, t.period) }.takeIf { rows.size == 5 }) { actions.open(Page.Detail(shelf, it.entry.key)) }
                        if (shelf == Shelf.GENRES) Help("A play counts toward each of its artist's genres.", Modifier.padding(top = 4.dp))
                    }
                }
                Panel("Hours of the Day") { HoursChart(m.hours, clock) }
                Panel("Days of the Week") { WeekdaysChart(m.weekdays) }
            }
        }
    }
}
