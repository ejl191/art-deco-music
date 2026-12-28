package com.ejl191.music.ui

import android.os.SystemClock
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.music.*
import com.ejl191.music.Tab
import com.ejl191.music.core.*
import com.ejl191.music.core.Period
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Shown until there is something to list. */
@Composable
fun WelcomeScreen(s: Screen, actions: Actions) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    TabTitle("Deco Music")
    Panel("Bring In Your Plays") {
        Text("Start with everything you have played so far, in a file made from last.fm.", style = MaterialTheme.typography.bodyMedium)
        UploadSteps(s, actions)
    }
    Panel("Note New Plays") {
        Text(if (s.phone.allowed) "This is on. Songs you play on this phone will appear here." else "Deco Music can add each song you play on this phone from now on.", style = MaterialTheme.typography.bodyMedium)
        if (!s.phone.allowed) TextButton({ actions.open(Page.Phone) }) { Text("Turn on phone listening") }
    }
}

/** The search box, the sort menu and the filter button over a list. */
@Composable
private fun Controls(tab: Tab, view: View, hint: String, order: Order, options: List<Sort>, onOrder: (Order) -> Unit, summary: String, lyrics: Boolean, actions: Actions) {
    SearchBox(view.text, view.cleared, hint, onText = { t -> actions.change(tab) { it.copy(text = t) } }) { actions.change(tab) { it.copy(text = "", cleared = it.cleared + 1) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SortButton(order, options, { actions.open(Page.Sorting(tab)) }, onOrder) }
        if (lyrics) TextButton({ actions.searchLyrics(view.text) }, Modifier.semantics { contentDescription = "Search lyrics" }) { Text("Lyrics") }
        TextButton({ actions.open(Page.Filters(tab)) }, Modifier.semantics { contentDescription = "Filter by date or genre" }) { Text("Filter") }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            listOfNotNull(summary, view.period.label.takeIf { view.period != Period.All }, view.genre?.let(::genreName)).joinToString(" · "),
            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (view.narrowed) TextButton({ actions.change(tab) { it.copy(period = Period.All, genre = null) } }, Modifier.semantics { contentDescription = "Clear the filter" }) { Text("Clear") }
    }
    HorizontalDivider(color = Deco.Line)
}

@Composable
private fun Nothing(view: View, s: Screen, actions: Actions) = Column(Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text("Nothing matches", style = MaterialTheme.typography.titleMedium, color = Deco.Accent)
    Help(if (view.narrowed) "Try fewer words, or clear the filter." else "Try fewer words, or part of a word.", Modifier.padding(top = 6.dp))
    if (s.settings.lyrics && view.text.isNotBlank()) TextButton({ actions.searchLyrics(view.text) }, Modifier.padding(top = 10.dp)) { Text("Look for this in lyrics", textAlign = TextAlign.Center) }
}

/** Every play. */
@Composable
fun PlaysScreen(p: PlaysList, s: Screen, actions: Actions) = Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
    val clock = rememberClock(s.today)
    val all = p.library.plays.size
    // The controls follow the person at once, while the list may take a moment.
    val order = s.place.order
    Controls(
        Tab.PLAYS, s.place.plays, "Search songs, artists, albums", order, Sort.forPlays, actions::order,
        if (p.plays.size == all) plays(all) else "${number(p.plays.size)} of ${plays(all)}", s.settings.lyrics, actions,
    )
    val list = rememberLazyListState()
    // A new order or search starts from the top. New plays do not move the list.
    var seen by rememberSaveable { mutableStateOf("${p.order} ${p.view}") }
    LaunchedEffect(p.order, p.view) { "${p.order} ${p.view}".let { if (it != seen) { seen = it; list.scrollToItem(0) } } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (s.phone.stopped) item("stopped") {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Android has stopped Deco Music from listening, so new plays are not being added.", Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Warning)
                    TextButton({ actions.open(Page.Phone) }) { Text("Fix") }
                }
            }
            s.playing?.let { now -> item("now") { Now(now) } }
            if (p.plays.isEmpty()) item { Nothing(p.view, s, actions) }
            items(p.plays.size) { i ->
                val play = p.plays[i]
                val song = p.library.song(play)
                val time = p.library.time(play)
                ListLine(
                    song.name, listOfNotNull(song.artist, p.library.album(play)?.name).joinToString(" · "), clock.day(time), Modifier.padding(end = 12.dp),
                    under = p.order.by.mapNotNull {
                        when (it.sort) {
                            Sort.TOTAL -> plays(p.library.total(play))
                            Sort.LENGTH -> if (song.lengthMs > 0) length(song.lengthMs) else "Length not known"
                            Sort.GENRE -> song.genres.firstOrNull()?.let(::genreName) ?: "No genre"
                            else -> null
                        }
                    }.take(2).ifEmpty { listOf(clock.time(time)) }.joinToString("\n"),
                ) { actions.open(Page.Detail(Shelf.SONGS, song.key)) }
            }
        }
        FastScroll(list, p.plays.size) { i ->
            val play = p.plays[i.coerceIn(p.plays.indices)]
            val song = p.library.song(play)
            when (p.order.first.sort) {
                Sort.TOTAL -> plays(p.library.total(play))
                Sort.TITLE -> initial(song.name); Sort.ARTIST -> initial(song.artist); Sort.ALBUM -> initial(p.library.album(play)?.name)
                Sort.GENRE -> song.genres.firstOrNull()?.let(::genreName) ?: "None"; Sort.LENGTH -> if (song.lengthMs > 0) length(song.lengthMs) else "Not known"
                else -> clock.month(p.library.time(play))
            }
        }
    }
}

private fun initial(name: String?) = name?.let { Titles.sortable(it).take(1).uppercase() } ?: "None"

/** Whether the song that is playing has counted, or how long until it does. */
@Composable
fun counting(p: Playing): String {
    if (p.counted) return "counted"
    val at = p.countsAt ?: return "too short to count"
    fun left() = ((at - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0)
    var seconds by remember(at) { mutableLongStateOf(left()) }
    LaunchedEffect(at) { while (seconds > 0) { delay(1_000); seconds = left() } }
    return if (seconds > 0) "counts in ${length((seconds * 1000).toInt())}" else "about to count"
}

/** What the phone is playing. */
@Composable
private fun Now(p: Playing) = Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text("Playing now, ${counting(p)}", style = MaterialTheme.typography.labelMedium, color = Deco.Accent)
        Text("${p.sound.track.title} · ${p.sound.track.artist}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Songs, artists, albums or genres, each on one line. The Library tab has chips to choose which; artists have their own tab. */
@Composable
fun LibraryScreen(tab: Tab, l: ShelfList, s: Screen, actions: Actions) = Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = if (tab == Tab.LIBRARY) 4.dp else 12.dp)) {
    val clock = rememberClock(s.today)
    val shelf = s.place.shelf(tab)!!
    if (tab == Tab.LIBRARY) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (Shelf.entries - Shelf.ARTISTS).forEach { FilterChip(it == shelf, { actions.shelf(it) }, { Text(it.label, maxLines = 1, softWrap = false) }) } }
    Controls(tab, s.place.view(tab), "Search ${shelf.label.lowercase()}", s.place.order(shelf), Sort.forShelf(shelf), { actions.orderShelf(shelf, it) }, count(l.shelf, l.rows.size), s.settings.lyrics && shelf == Shelf.SONGS, actions)
    val list = rememberLazyListState()
    var seen by rememberSaveable { mutableStateOf("${l.shelf} ${l.order} ${l.view}") }
    LaunchedEffect(l.shelf, l.order, l.view) { "${l.shelf} ${l.order} ${l.view}".let { if (it != seen) { seen = it; list.scrollToItem(0) } } }
    val byPlays = l.order.first == By(Sort.PLAYS)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (l.rows.isEmpty()) item {
                if (l.shelf == Shelf.GENRES && l.library.genres.isEmpty()) Help("Genres appear here once they have been looked up. That starts by itself after you add plays, and needs a connection.", Modifier.padding(vertical = 32.dp)) else Nothing(l.view, s, actions)
            }
            itemsIndexed(l.rows) { i, r ->
                val figures = r.figures(l.order, clock)
                ListLine(r.name(), r.detail(), figures.first(), Modifier.padding(end = 12.dp), under = figures.drop(1).joinToString("\n").ifEmpty { null }, rank = if (byPlays && l.view.text.isBlank()) i + 1 else null) {
                    actions.open(Page.Detail(l.shelf, r.entry.key))
                }
            }
        }
        FastScroll(list, l.rows.size) { i ->
            val r = l.rows[i.coerceIn(l.rows.indices)]
            when (l.order.first.sort) { Sort.NAME -> initial(r.entry.name); Sort.ARTIST -> initial(r.entry.artist); Sort.ALBUM -> initial(r.entry.album); Sort.GENRE -> r.entry.genres.firstOrNull()?.let(::genreName) ?: "None"; else -> r.figure(l.order.first.sort, clock) }
        }
    }
}

private fun count(shelf: Shelf, n: Int) = "${number(n)} ${shelf.label.lowercase().let { if (n == 1) it.dropLast(1) else it }}"

/** Dates and genre for a list. Every choice applies at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterScreen(tab: Tab, s: Screen, actions: Actions) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    val view = s.place.view(tab)
    PageTitle("Filter", tab.label, actions::back) { if (view.narrowed) TextButton({ actions.change(tab) { it.copy(period = Period.All, genre = null) } }) { Text("Clear") } }
    Panel("Dates") { Periods(view.period, s.library?.years, s.today) { p -> actions.change(tab) { it.copy(period = p) } } }
    val genres = remember(s.library) { s.library?.rows(Shelf.GENRES, Filter(), Order(Sort.PLAYS), s.today).orEmpty().map { it.entry.name } }
    if (s.place.shelf(tab) != Shelf.GENRES) Panel("Genre") {
        if (genres.isEmpty()) Help("Genres appear here once they have been looked up.")
        var every by rememberSaveable { mutableStateOf(false) }
        val listed = if (every) genres else (genres.take(MOST) + listOfNotNull(view.genre)).distinct()
        Chips(listed, view.genre, ::genreName) { g -> actions.change(tab) { it.copy(genre = if (it.genre == g) null else g) } }
        if (!every && genres.size > MOST) TextButton({ every = true }) { Text("Show all ${number(genres.size)}") }
    }
    ShowButton(tab, s, actions)
}

/** Goes back to the list, and says how much is in it. */
@Composable
fun ShowButton(tab: Tab, s: Screen, actions: Actions) {
    val found = if (s.place.shelf(tab) != null) s.list(tab)?.let { count(it.shelf, it.rows.size) } else s.plays?.let { plays(it.plays.size) }
    MainButton(listOfNotNull("Show", found).joinToString(" "), onClick = actions::back)
}
private const val MOST = 24

/** Chips for a stretch of time, and a way to pick exact dates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Periods(chosen: Period, years: IntRange?, today: LocalDate, onPick: (Period) -> Unit) {
    Chips(listOf(Period.All, Period.Past(7), Period.Past(30), Period.Past(90), Period.Past(365)), chosen, { it.label }, onPick = onPick)
    if (years != null) { Help("Year", Modifier.padding(top = 8.dp)); Chips(years.reversed().map { Period.Year(it) }, chosen, { it.label }, onPick = onPick) }
    Help("Exact dates", Modifier.padding(top = 8.dp))
    val between = chosen as? Period.Between
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DateChip("From", between?.from, today) { from -> onPick(tidy(from, between?.to?.takeIf { from == null || it >= from })) }
        DateChip("To", between?.to, today) { to -> onPick(tidy(between?.from?.takeIf { to == null || it <= to }, to)) }
    }
}

private fun tidy(from: String?, to: String?): Period = if (from == null && to == null) Period.All else Period.Between(from, to)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateChip(name: String, date: String?, today: LocalDate, onPick: (String?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    FilterChip(date != null, { open = true }, { Text(if (date == null) "$name any day" else "$name ${Clock(today.minusYears(200), false).day(LocalDate.parse(date))}") })
    if (open) {
        val state = rememberDatePickerState((date?.let(LocalDate::parse) ?: today).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            { open = false }, { TextButton({ onPick(state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }); open = false }) { Text("Choose") } },
            dismissButton = { TextButton({ onPick(null); open = false }) { Text("Any day") } }, shape = MaterialTheme.shapes.extraSmall, colors = DatePickerDefaults.colors(containerColor = Deco.Panel),
        ) { DatePicker(state, showModeToggle = true, colors = DatePickerDefaults.colors(containerColor = Deco.Panel)) }
    }
}
