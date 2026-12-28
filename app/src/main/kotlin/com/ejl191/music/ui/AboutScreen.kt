package com.ejl191.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.music.About
import com.ejl191.music.Actions
import com.ejl191.music.Page
import com.ejl191.music.Sought
import com.ejl191.music.core.Row as Line
import com.ejl191.music.core.Shelf
import com.ejl191.music.plays

/** Everything about one song, artist, album or genre. */
@Composable
fun AboutScreen(a: About, s: Screen, actions: Actions) {
    val clock = rememberClock(s.today)
    val entry = a.row.entry
    val song = entry.shelf == Shelf.SONGS
    val sleeve = s.sleeve?.takeIf { it.of.shelf == entry.shelf && it.of.key == entry.key }
    var every by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        fun part(content: @Composable () -> Unit) = item { Box(Modifier.padding(bottom = 16.dp)) { content() } }
        part { PageTitle(a.row.name(), entry.artist, actions::back) }
        if (s.settings.covers && (song || entry.shelf == Shelf.ALBUMS)) part { Cover(sleeve?.cover ?: Sought.Looking, (if (song) a.albums.firstOrNull()?.name() else null) ?: a.row.name(), actions::lookAgain) }
        if (song) part { ListenButton(entry.name, entry.artist.orEmpty(), s, actions) }
        if (entry.shelf == Shelf.ARTISTS) part { MainButton("Explore similar artists") { actions.open(Page.Similar(entry.name)) } }
        part {
            Panel("At a Glance") {
                Facts(
                    "Plays" to number(a.row.plays), "Listening time" to spent(a.row.listenedMs, a.row.unknown, a.row.plays),
                    "First played" to clock.day(a.row.first), "Last played" to clock.day(a.row.last),
                    "Length" to if (song) (if (entry.lengthMs > 0) length(entry.lengthMs) else "Not known yet") else null,
                    "Songs played" to if (!song) number(a.row.songs) else null,
                    "Genres" to if (entry.shelf != Shelf.GENRES) entry.genres.joinToString(", ").replaceFirstChar(Char::uppercase).ifEmpty { null } else null,
                )
                if (entry.shelf == Shelf.SONGS || entry.shelf == Shelf.ALBUMS) TextButton({ actions.open(Page.Detail(Shelf.ARTISTS, a.library.artists[entry.artistIndex].key)) }) { Text("See ${entry.artist}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (song && s.settings.lyrics) part { LyricsPanel(sleeve?.lyrics ?: Sought.Looking, actions::lookAgain) }
        if (a.row.plays > 1) part { Panel("Plays Over Time") { PlaysChart(a.summary, clock) } }
        if (a.artists.isNotEmpty()) part { Part("Artists", a.artists, actions) }
        if (a.songs.isNotEmpty()) part { Part("Songs", a.songs, actions) }
        if (a.albums.isNotEmpty()) part { Part(if (song) "Played From" else "Albums", a.albums, actions) }
        if (a.versions.size > 1) part {
            Panel("Counted Together") {
                a.versions.forEach { (title, count) -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium); Text(number(count), style = MaterialTheme.typography.bodyMedium) } }
                Help("To count these apart, turn off Count versions together in Settings.", Modifier.padding(top = 8.dp))
            }
        }
        if (entry.shelf != Shelf.GENRES) {
            item { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Text("Every Play", style = MaterialTheme.typography.titleMedium, color = Deco.Accent); Ornament(Modifier.padding(top = 6.dp)) } }
            val shown = if (every) a.plays.size else minOf(a.plays.size, 10)
            items(shown) { i ->
                val play = a.plays[i]
                val at = a.library.time(play)
                val title = a.library.song(play).name
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${clock.day(at)}, ${clock.time(at)}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            listOfNotNull(title.takeIf { !song }, a.library.album(play)?.name?.takeIf { entry.shelf != Shelf.ALBUMS }, a.library.plays.listened[play].takeIf { it >= 0 }?.let { "heard ${length(it)}" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton({ actions.remove(a.library.plays.id[play], title) }, Modifier.semantics { contentDescription = "Remove the play of $title on ${clock.day(at)} at ${clock.time(at)}" }) { Text("Remove") }
                }
            }
            if (shown < a.plays.size) item { TextButton({ every = true }) { Text("Show all ${plays(a.plays.size)}") } }
        }
    }
}

/** Opens a song, or an artist when [title] is empty, in the player chosen in Settings. */
@Composable
fun ListenButton(title: String, artist: String, s: Screen, actions: Actions) =
    MainButton("Listen on ${s.settings.listenIn.label.replaceFirstChar { if (it == 'T') 't' else it }}") { actions.listen(title, artist) }

/** The most played songs, albums or artists that belong here, and the rest on request. */
@Composable
private fun Part(title: String, rows: List<Line>, actions: Actions) = Panel(title) {
    var shown by rememberSaveable { mutableIntStateOf(5) }
    rows.take(shown).forEach { r -> ListLine(r.name(), r.entry.artist?.takeIf { rows.any { o -> o.entry.artist != r.entry.artist } }, plays(r.plays)) { actions.open(Page.Detail(r.entry.shelf, r.entry.key)) } }
    if (rows.size > shown) TextButton({ shown += 50 }) { Text(if (rows.size <= shown + 50) "Show all ${number(rows.size)}" else "Show more") }
}
