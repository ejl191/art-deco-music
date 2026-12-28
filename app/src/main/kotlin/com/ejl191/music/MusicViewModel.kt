package com.ejl191.music

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ejl191.music.core.*
import com.ejl191.music.core.Period
import com.ejl191.music.ui.Sleeve
import com.ejl191.music.widget.MusicWidget
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate

/** Where the person is in the app. Survives the phone closing it in the background. */
@Serializable
data class Place(
    val tab: Tab = Tab.PLAYS, val pages: List<Page> = emptyList(),
    val plays: View = View(), val artists: View = View(), val library: View = View(), val order: Order = Order(Sort.DATE),
    /** What the Library shows. Artists have their own tab. */
    val shelf: Shelf = Shelf.SONGS, val shelfOrders: Map<Shelf, Order> = emptyMap(), val trends: Period = Period.Past(30),
    /** Similar artists leave out the ones already played. */
    val newOnly: Boolean = false,
    /** The phrase looked for in lyrics. */
    val phrase: View = View(),
) {
    fun view(tab: Tab) = when (tab) { Tab.ARTISTS -> artists; Tab.LIBRARY -> library; else -> plays }
    /** What the list on [tab] adds plays up by, or null where it shows every play. */
    fun shelf(tab: Tab): Shelf? = when (tab) { Tab.ARTISTS -> Shelf.ARTISTS; Tab.LIBRARY -> shelf; else -> null }
    fun change(tab: Tab, change: (View) -> View) = when (tab) { Tab.ARTISTS -> copy(artists = change(artists)); Tab.LIBRARY -> copy(library = change(library)); else -> copy(plays = change(plays)) }
    /** The list of [shelf] for a stretch of time, most played first. */
    fun browse(shelf: Shelf, period: Period): Place {
        val to = if (shelf == Shelf.ARTISTS) Tab.ARTISTS else Tab.LIBRARY
        return copy(tab = to, pages = emptyList(), shelf = if (to == Tab.LIBRARY) shelf else this.shelf, shelfOrders = shelfOrders + (shelf to Order(Sort.PLAYS))).change(to) { View(period = period, cleared = it.cleared + 1) }
    }
    fun order(shelf: Shelf) = shelfOrders[shelf] ?: Order(Sort.PLAYS)
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MusicViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app), Actions {
    private val music = app as MusicApp
    private val history = music.history
    init { Gather.start(music) } // After an update that brought this, the library is already here.
    private val io = Dispatchers.IO

    val settings: StateFlow<Settings> = history.settings
    val reading: StateFlow<Reading> = music.reading
    val playing: StateFlow<Playing?> = music.playing

    // Where the person is

    private val places = MutableStateFlow(handle.get<String>("place")?.let { runCatching { Json.decodeFromString<Place>(it) }.getOrNull() }?.let { if (it.shelf == Shelf.ARTISTS) it.copy(shelf = Shelf.SONGS) else it } ?: history.orders().let { Place(order = it.plays, shelfOrders = it.shelves) })
    val place: StateFlow<Place> = places
    private fun go(change: (Place) -> Place) { places.update(change); handle["place"] = Json.encodeToString(places.value) }

    override fun show(tab: Tab) = go { it.copy(tab = tab, pages = emptyList()) }
    override fun open(page: Page) { if (page == Page.Phone) checkPhone(); if (page == Page.Export && forms.value?.name.isNullOrEmpty()) viewModelScope.launch { forms.value = withContext(io) { history.exportForm() } }; go { it.copy(pages = it.pages + page) } }
    override fun back() = go { it.copy(pages = it.pages.dropLast(1)) }
    override fun change(tab: Tab, change: (View) -> View) = go { it.change(tab, change) }
    override fun order(order: Order) { go { it.copy(order = order) }; save { history.keepOrders { it.copy(plays = order) } } }
    override fun shelf(shelf: Shelf) = go { it.copy(shelf = shelf) }
    override fun orderShelf(shelf: Shelf, order: Order) { go { it.copy(shelfOrders = it.shelfOrders + (shelf to order)) }; save { history.keepOrders { it.copy(shelves = it.shelves + (shelf to order)) } } }
    override fun browse(shelf: Shelf, period: Period) = go { it.browse(shelf, period) }
    override fun trends(period: Period) = go { it.copy(trends = period) }
    override fun searchLyrics(phrase: String) = go { it.copy(phrase = View(phrase.trim(), cleared = it.phrase.cleared + 1), pages = it.pages + Page.Lyrics) }
    override fun phrase(change: (View) -> View) = go { it.copy(phrase = change(it.phrase)) }
    override fun newOnly(on: Boolean) = go { it.copy(newOnly = on) }

    /** The real date, so that an app left open moves on at midnight. */
    val today = MutableStateFlow(LocalDate.now())

    // The library

    val library: StateFlow<Library?> = combine(history.changes, settings.map { it.merge }.distinctUntilChanged()) { _, merge -> merge }.conflate().mapLatest { merge ->
        withContext(io) { history.load() }.let { withContext(Dispatchers.Default) { Library(it.artists, it.songs, it.albums, it.plays, merge) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val loaded = library.filterNotNull()

    private fun <T, R> Flow<T>.working(work: suspend (T) -> R): Flow<R> = mapLatest { withContext(Dispatchers.Default) { work(it) } }
    private fun <T> Flow<T>.kept(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val playsList: StateFlow<PlaysList?> = combine(loaded, places.map { it.plays to it.order }.distinctUntilChanged(), today, ::Triple)
        .working { (l, p, t) -> PlaysList(l, p.first, p.second, l.plays(p.first.filter, p.second, t)) }.kept()

    private fun shelfList(tab: Tab): StateFlow<ShelfList?> = combine(loaded, places.map { p -> p.shelf(tab)!!.let { Triple(it, p.view(tab), p.order(it)) } }.distinctUntilChanged(), today, ::Triple)
        .working { (l, p, t) -> ShelfList(l, p.first, p.second, p.third, l.rows(p.first, p.second.filter, p.third, t)) }.kept()
    val artistList = shelfList(Tab.ARTISTS)
    val libraryList = shelfList(Tab.LIBRARY)

    val trends: StateFlow<Trends?> = combine(loaded, places.map { it.trends }.distinctUntilChanged(), today, ::Triple).working { (l, p, t) ->
        Trends(l, p, l.summary(p, t), Shelf.entries.associateWith { l.rows(it, Filter(period = p), Order(Sort.PLAYS), t).take(5) })
    }.kept()

    val about: StateFlow<About?> = combine(loaded, places.map { it.pages.lastOrNull { p -> p is Page.Detail } as Page.Detail? }.distinctUntilChanged(), today, ::Triple).working { (l, p, t) ->
        val entry = p?.let { l.find(it.shelf, it.key) } ?: return@working null
        About(
            l, l.row(entry)!!, l.summary(Period.All, t, entry), if (entry.shelf == Shelf.SONGS) l.versions(entry) else emptyList(),
            if (entry.shelf != Shelf.SONGS) l.within(entry, Shelf.SONGS) else emptyList(),
            if (entry.shelf == Shelf.ARTISTS || entry.shelf == Shelf.SONGS) l.within(entry, Shelf.ALBUMS) else emptyList(),
            if (entry.shelf == Shelf.GENRES) l.within(entry, Shelf.ARTISTS) else emptyList(), l.playsOf(entry),
        )
    }.kept()

    // Similar artists

    private val explorer = Explorer(music)
    private val asks = MutableStateFlow(0)
    override fun lookAgain() { asks.value++ }

    private class Answer(val page: Page.Similar, val artists: List<Similar>? = null, val problem: String? = null)
    private val answers: Flow<Answer?> = combine(places.map { it.pages.lastOrNull { p -> p is Page.Similar } as Page.Similar? }.distinctUntilChanged(), asks) { p, _ -> p }.transformLatest { p ->
        if (p == null) { emit(null); return@transformLatest }
        val now = System.currentTimeMillis()
        val known = withContext(io) { explorer.known(p, now) }
        if (known == null) emit(Answer(p))
        emit(if (known != null) Answer(p, known) else try { Answer(p, withContext(io) { explorer.find(p, now) }) } catch (e: IOException) { Answer(p, problem = Explorer.explain(e)) })
    }
    val alike: StateFlow<Alike?> = combine(loaded, answers, today, ::Triple).working { (l, a, t) ->
        a?.let { Alike(it.page, it.artists?.let { found -> Explorer.match(found, l, withContext(io) { history.artistNames() }, t) }, it.problem) }
    }.kept()

    // Covers and lyrics

    /** [cover] and [lyrics] are what to look for. */
    private data class Wish(val page: Page.Detail, val work: Work, val cover: Boolean, val lyrics: Boolean)
    private fun wish(a: About, covers: Boolean, lyrics: Boolean): Wish? {
        val e = a.row.entry
        val song = e.shelf == Shelf.SONGS
        if (!song && e.shelf != Shelf.ALBUMS) return null
        return Wish(Page.Detail(e.shelf, e.key), Work(e.artist.orEmpty(), if (song) a.albums.firstOrNull()?.entry?.name else e.name, if (song) e.name else a.songs.firstOrNull()?.entry?.name, e.lengthMs), covers, lyrics && song)
    }
    private fun <T : Any> seek(wanted: Boolean, find: suspend () -> T?): Flow<Sought<T>?> = flow {
        if (!wanted) { emit(null); return@flow }
        emit(Sought.Looking)
        emit(try { withContext(io) { find() }?.let { Sought.Found(it) } ?: Sought.None } catch (e: IOException) { Sought.Problem(Explorer.explain(e)) })
    }
    val sleeve: StateFlow<Sleeve?> = combine(
        // A length that is learned while the page is open is no reason to start over.
        combine(about, settings) { a, s -> a?.let { wish(it, s.covers, s.lyrics) } }.distinctUntilChanged { a, b -> a?.copy(work = a.work.copy(lengthMs = 0)) == b?.copy(work = b.work.copy(lengthMs = 0)) }, asks,
    ) { w, _ -> w }.transformLatest { w ->
        if (w == null) emit(null) else emitAll(combine(
            seek(w.cover) { music.liner.cover(w.work)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }, seek(w.lyrics) { music.liner.lyrics(w.work) },
        ) { cover, lyrics -> Sleeve(w.page, cover, lyrics) })
    }.kept()

    // Searching lyrics

    /** Emits at once, then at most every few seconds, as lyrics come in one song at a time. */
    private val gathered: Flow<Long> = music.words.changes.transform { emit(it); delay(4_000) }
    /** The songs of the library by the key their lyrics go by. Where several share one, the most played stands for all. */
    private val songs: Flow<Map<String, Row>> = combine(loaded, today, ::Pair).working { (l, t) -> l.rows(Shelf.SONGS, Filter(), Order(Sort.PLAYS), t).asReversed().associateBy { Words.key(it.entry.artist.orEmpty(), it.entry.name) } }
    val covered: StateFlow<Covered?> = combine(songs, gathered) { s, _ -> s }.working { s ->
        val known = withContext(io) { music.words.known(System.currentTimeMillis()) }
        Covered(s.size, s.keys.count { it in known }, s.keys.count { known[it] == true })
    }.kept()

    private val texts: Flow<List<Words.Text>> = gathered.mapLatest { withContext(io) { music.words.texts() } }
    val hits: StateFlow<Hits?> = places.map { p -> p.phrase.text.takeIf { Page.Lyrics in p.pages } }.distinctUntilChanged().flatMapLatest { text ->
        if (text == null) flowOf(null) else combine(songs, texts, ::Pair).onStart { delay(150) }.working { (s, t) -> search(text, s, t) } // Waits for a pause in typing.
    }.kept()

    private suspend fun search(text: String, songs: Map<String, Row>, texts: List<Words.Text>): Hits = coroutineScope {
        val phrase = Phrase(text)
        val found = if (phrase.isEmpty) emptyList() else texts.chunked(texts.size / 4 + 1).map { part ->
            async { part.mapNotNull { t -> ensureActive(); songs[t.key]?.let { row -> phrase.find(t.prepared)?.let { Triple(t.key, row, it) } } } }
        }.awaitAll().flatten().sortedWith(compareBy({ -it.third.score }, { -it.second.plays }))
        val (exact, near) = found.partition { it.third.exact }
        fun show(all: List<Triple<String, Row, Phrase.Match>>, most: Int) = all.take(most).mapNotNull { (key, row, m) ->
            music.words[key]?.lyrics?.let { Phrase.lines(it.text) }?.takeIf { m.to < it.size }?.let { Hit(row, it.subList(m.from, m.to + 1).joinToString(" / ") { line -> line.trim() }) }
        }
        withContext(io) { Hits(text, exact.size, show(exact, 200), show(near, 30)) }
    }

    val data: StateFlow<DataState> = history.changes.mapLatest { withContext(io) { DataState(history.count(), history.uploads(), history.toLookUp()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DataState())

    // The phone

    private val checks = MutableStateFlow(0)
    val phone: StateFlow<PhoneState> = combine(checks, Listener.connected, Listener.stopped, history.changes) { _, connected, stopped, _ -> connected to stopped }.mapLatest { (connected, stopped) ->
        withContext(io) { PhoneState(Listener.allowed(music), connected, stopped && !connected, Players.find(music, history.heardApps() + settings.value.apps.keys), history.pause()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhoneState())
    fun checkPhone() { Listener.wake(music); checks.value++ }
    override fun wakeListener() { Listener.restart(music); checkPhone(); notices.value = Notice("Asked Android to start listening again.") }

    // Changes

    private val notices = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = notices
    fun noticeShown(n: Notice) { notices.compareAndSet(n, null) }
    fun say(text: String) { notices.value = Notice(text) }

    private fun save(work: suspend () -> Unit) = viewModelScope.launch {
        try {
            withContext(io) { work() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            say("That could not be saved. Check that the phone has free space.")
        }
    }
    private fun redraw() = MusicWidget.redrawAll(music)

    override fun remove(play: Long, title: String) {
        save { history.setGone(play, true); redraw(); notices.value = Notice("Removed one play of $title") { save { history.setGone(play, false); redraw() } } }
    }
    override fun update(change: (Settings) -> Settings) {
        val before = settings.value
        save {
            history.update(change)
            if (settings.value.lookUp != before.lookUp) if (settings.value.lookUp) LookUp.start(music) else LookUp.stop(music)
            if (settings.value.gather != before.gather) if (settings.value.gather) Gather.start(music) else Gather.stop(music)
        }
    }

    fun read(file: Uri) = music.read(file)
    override fun clearReading() { if (!reading.value.busy) music.reading.value = Reading() }
    override fun removeUpload(upload: Upload) { save { history.removeUpload(upload.id); redraw(); say("Removed ${plays(upload.plays)}") } }
    override fun removeEverything() { save { history.removeEverything(); music.liner.clear(); redraw(); say("Removed every play") }; clearReading() }

    // Exporting from last.fm

    val export: StateFlow<ExportState> = music.exporter.state
    private val forms = MutableStateFlow<ExportForm?>(null)
    /** What the export page starts with. */
    val exportForm: StateFlow<ExportForm?> = forms
    init { viewModelScope.launch { forms.value = withContext(io) { history.exportForm() } } }
    override fun export(form: ExportForm) {
        clearReading()
        music.exporter.start(form, LocalDate.now(), System.currentTimeMillis() / 1000)
        forms.value = form
        save { history.keepExportForm(form) }
    }
    override fun stopExport() = music.exporter.stop()
    override fun addExport() = music.exporter.add()
    fun writeExport(file: Uri) = write { music.exporter.write(file).let { if (export.value.ready?.form?.kind == LastFm.Kind.LOVED) "Saved the loved songs" else "Saved ${plays(it)}" } }

    fun writeCopy(file: Uri) = write { "Saved ${plays(history.write(music.contentResolver.openOutputStream(file, "wt") ?: throw IOException("No file")))}" }

    private fun write(work: () -> String) {
        viewModelScope.launch {
            say(
                try {
                    withContext(io) { work() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    "The copy could not be saved. Try another folder."
                },
            )
        }
    }

    override fun listen(title: String, artist: String) = start(Players.listen(settings.value.listenIn, if (settings.value.merge) Titles.clean(title) else title, artist), "No app on this phone can open that. You can choose another under Settings, Listen Button.")
    override fun web(address: String) = start(listOf(Intent(Intent.ACTION_VIEW, Uri.parse(address))), "No browser found. The address is $address")
    override fun allowListening() = start(Listener.screens(music), "Open Android's Settings, search for \"notification access\", and turn on Deco Music.")
    override fun openAppInfo() = start(listOf(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", music.packageName, null))), "Open Android's Settings, then Apps, then Deco Music.")

    /** Opens the first of [intents] that some app can handle. */
    private fun start(intents: List<Intent>, otherwise: String) {
        if (intents.none { runCatching { music.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }) say(otherwise)
    }
}
