package com.ejl191.music

import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.ejl191.music.core.*
import com.ejl191.music.core.Period
import com.ejl191.music.ui.*
import com.ejl191.music.widget.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private var screen by mutableStateOf(Fixtures.screen(Place(), Screen(Settings(look = Look.MIDNIGHT), Place(), Fixtures.today, data = DataState(4_812, listOf(Upload(1, "recenttracks-someone-1798329600.csv", 1798329600000, 4_808)), ToLookUp(3, 11, 9, 36)))))
    private val asked = mutableListOf<String>()
    private fun go(change: (Place) -> Place) { screen = Fixtures.screen(change(screen.place), screen) }

    private val actions = object : Actions {
        override fun show(tab: Tab) = go { it.copy(tab = tab, pages = emptyList()) }
        override fun open(page: Page) = go { it.copy(pages = it.pages + page) }
        override fun back() = go { it.copy(pages = it.pages.dropLast(1)) }
        override fun change(tab: Tab, change: (View) -> View) = go { it.change(tab, change) }
        override fun order(order: Order) = go { it.copy(order = order) }
        override fun shelf(shelf: Shelf) = go { it.copy(shelf = shelf) }
        override fun orderShelf(shelf: Shelf, order: Order) = go { it.copy(shelfOrders = it.shelfOrders + (shelf to order)) }
        override fun browse(shelf: Shelf, period: Period) = go { it.browse(shelf, period) }
        override fun trends(period: Period) = go { it.copy(trends = period) }
        override fun newOnly(on: Boolean) = go { it.copy(newOnly = on) }
        override fun searchLyrics(phrase: String) = go { it.copy(phrase = View(phrase), pages = it.pages + Page.Lyrics) }
        override fun phrase(change: (View) -> View) = go { it.copy(phrase = change(it.phrase)) }
        override fun lookAgain() { asked += "look again" }
        override fun remove(play: Long, title: String) { asked += "remove $title" }
        override fun listen(title: String, artist: String) { asked += "listen $title $artist" }
        override fun chooseFile() { asked += "choose" }
        override fun saveCopy() { asked += "copy" }
        override fun removeUpload(upload: Upload) { asked += "remove ${upload.id}" }
        override fun removeEverything() { asked += "remove everything" }
        override fun allowListening() { asked += "allow" }
        override fun wakeListener() { asked += "wake" }
        override fun export(form: ExportForm) { asked += "export $form"; screen = screen.copy(exportForm = form, export = ExportState(true, 3, 12)) }
        override fun stopExport() { asked += "stop"; screen = screen.copy(export = ExportState()) }
        override fun addExport() { asked += "add" }
        override fun saveExport() { asked += "save" }
        override fun web(address: String) { asked += address }
        override fun update(change: (Settings) -> Settings) { screen = screen.copy(settings = change(screen.settings)) }
    }

    private fun show(palette: Palette = Palette.MIDNIGHT) = rule.setContent { DecoTheme(palette) { HomeScreen(screen, null, {}, actions) } }
    private fun shot(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage("build/shots/$name.png") }
    private fun tap(text: String) = rule.onNodeWithText(text).performClick()
    private fun tapTab(tab: Tab) = rule.onNode(hasText(tab.label) and hasClickAction() and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
    private fun reach(text: String) = rule.onNodeWithText(text).performScrollTo()

    @Test fun `plays can be searched, sorted and filtered`() {
        screen = screen.copy(playing = Playing(Sound(Track("Friday Morning", "Khruangbin"), 408_000, "com.spotify.music"), false, SystemClock.elapsedRealtime() + 144_000))
        show()
        rule.onNodeWithText("Playing now, counts in 2:24").assertExists()
        shot("plays")
        rule.onNodeWithText("Search songs, artists, albums").performTextInput("bowie heroes")
        rule.waitForIdle()
        rule.onNodeWithText(" of ${plays(screen.library!!.plays.size)}", substring = true).assertExists()
        assertTrue(screen.plays!!.plays.all { screen.library!!.song(it).artist == "David Bowie" })
        shot("plays-search")
        rule.onNodeWithContentDescription("Clear the search").performClick()
        assertEquals("", screen.place.plays.text)
        rule.onNodeWithContentDescription("Sorted by Date played", substring = true).performClick()
        rule.waitForIdle()
        rule.onNode(hasText("Artist") and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals(Order(Sort.ARTIST), screen.place.order)
        rule.onNodeWithContentDescription("Sorted by Artist, A to Z. Change").performClick()
        tap("Z to A")
        assertEquals(Order(Sort.ARTIST, true), screen.place.order)
        shot("plays-by-artist")
        rule.onNodeWithContentDescription("Filter by date or genre").performClick()
        shot("filter")
        tap("Past 30 days")
        reach("Jazz").performClick()
        assertEquals(View(period = Period.Past(30), genre = "jazz", cleared = 1), screen.place.plays)
        rule.onNodeWithText("Show ", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("Past 30 days · Jazz", substring = true).assertExists()
        shot("plays-filtered")
        rule.onNodeWithContentDescription("Clear the filter").performClick()
        assertEquals(View(cleared = 1), screen.place.plays)
    }

    @Test fun `lists can be sorted by several fields`() {
        show()
        rule.onNodeWithContentDescription("Sorted by Date played, newest first. Change").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Total plays").assertExists()
        rule.onNodeWithText("Sort by several fields").performClick()
        assertEquals(Page.Sorting(Tab.PLAYS), screen.place.pages.single())
        rule.onNodeWithText("Start over").assertDoesNotExist()
        rule.onAllNodesWithText("Remove").assertCountEquals(0)
        fun add(field: String) = rule.onNode(hasText(field) and hasClickAction()).performScrollTo().performClick()
        add("Artist")
        add("Total plays")
        assertEquals(Order(listOf(By(Sort.DATE), By(Sort.ARTIST), By(Sort.TOTAL))), screen.place.order)
        rule.onNodeWithContentDescription("Remove Date played").performScrollTo().performClick()
        tap("Z to A")
        shot("sort-fields")
        rule.onNodeWithContentDescription("Move Total plays up").performClick()
        assertEquals(Order(listOf(By(Sort.TOTAL), By(Sort.ARTIST, true))), screen.place.order)
        rule.onNodeWithContentDescription("Move Artist up").performClick()
        rule.onNodeWithText("Show ", substring = true).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Sorted by Artist, Z to A, then total plays, most first. Change").assertExists()
        rule.onNodeWithText("Artist, then total plays").assertExists()
        val l = screen.library!!
        val top = screen.plays!!.plays.map { l.song(it).artist to l.total(it) }
        val runs = top.map { it.first }.filterIndexed { i, artist -> i == 0 || top[i - 1].first != artist }
        assertEquals("Each artist stands together", runs.distinct(), runs)
        assertEquals("Tyler, The Creator" to "Björk", runs.first() to runs.last())
        assertTrue(top.zipWithNext().all { (a, b) -> a.first != b.first || a.second >= b.second })
        assertTrue(rule.onAllNodesWithText(plays(top[0].second), substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("plays-by-fields")
        // With several fields in use, the button leads back to them.
        rule.onNodeWithText("Artist, then total plays").performClick()
        tap("Start over")
        assertEquals(Order(Sort.DATE), screen.place.order)
        actions.back()

        tapTab(Tab.LIBRARY)
        actions.orderShelf(Shelf.SONGS, Order(listOf(By(Sort.GENRE), By(Sort.PLAYS), By(Sort.LAST))))
        rule.waitForIdle()
        rule.onNodeWithText("Genre, then plays, then last played").assertExists()
        shot("library-by-fields")
    }

    @Test fun `artists have their own tab`() {
        show(Palette.IVORY)
        tapTab(Tab.ARTISTS)
        rule.onNodeWithText("11 artists").assertExists()
        shot("artists")
        rule.onNodeWithContentDescription("Sorted by Plays, most first. Change").performClick()
        rule.waitForIdle()
        shot("sort-menu")
        tap("Listening time")
        assertEquals(Order(Sort.LISTENED), screen.place.order(Shelf.ARTISTS))
        shot("artists-by-time")
        rule.onNodeWithContentDescription("Sorted by Listening time, most first. Change").performClick()
        tap("Sort by several fields")
        rule.onNode(hasText("Name") and hasClickAction()).performScrollTo().performClick()
        assertEquals(Order(listOf(By(Sort.LISTENED), By(Sort.NAME))), screen.place.order(Shelf.ARTISTS))
        rule.onNodeWithText("Show 11 artists").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Filter by date or genre").performClick()
        tap("Past 7 days")
        rule.onNodeWithText("Show ", substring = true).performScrollTo().performClick()
        assertEquals(View(period = Period.Past(7)), screen.place.artists)
        assertEquals("The other lists keep their own filter", View() to View(), screen.place.plays to screen.place.library)
        rule.onNodeWithContentDescription("Clear the filter").performClick()
        rule.onNodeWithText("Search artists").performTextInput("bowie")
        rule.onNodeWithText("1 artist").assertExists()
        tap("David Bowie")
        rule.onNodeWithText("At a Glance").assertExists()
        assertEquals(Page.Detail(Shelf.ARTISTS, screen.about!!.row.entry.key), screen.place.pages.single())
    }

    @Test fun `the library lists songs, albums and genres`() {
        go { it.copy(tab = Tab.LIBRARY) }
        show(Palette.IVORY)
        shot("library-songs")
        tap("Albums")
        rule.onNodeWithText("Disintegration").assertExists()
        tap("Genres")
        shot("library-genres")
        rule.onNodeWithText("Search genres").performTextInput("nothing like this")
        rule.onNodeWithText("Nothing matches").assertExists()
    }

    @Test fun `a song shows its plays, versions and artist`() {
        show()
        rule.onNodeWithText("Search songs, artists, albums").performTextInput("heroes")
        rule.waitForIdle()
        rule.onAllNodesWithText("\"Heroes\"")[0].performClick()
        shot("song")
        tap("Listen on Spotify")
        assertEquals("listen \"Heroes\" David Bowie", asked.last())
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Counted Together"))
        rule.onNodeWithText("\"Heroes\" - 2017 Remaster").assertExists()
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Show all", substring = true))
        shot("song-plays")
        rule.onAllNodesWithText("Remove")[0].performClick()
        assertEquals("remove \"Heroes\"", asked.last())
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("See David Bowie"))
        tap("See David Bowie")
        shot("artist")
        assertEquals(2, screen.place.pages.size)
    }

    @Test fun `a song shows its cover and lyrics`() {
        val page = Page.Detail(Shelf.SONGS, screen.library!!.entries(Shelf.SONGS).first { it.name == "Kyoto" }.key)
        val cover = Sought.Found(Fixtures.picture.asImageBitmap())
        fun sleeve(cover: Sought<ImageBitmap>, lyrics: Sought<Lyrics>) { screen = screen.copy(sleeve = Sleeve(page, cover, lyrics)); rule.waitForIdle() }
        fun list() = rule.onNode(hasScrollToIndexAction())
        actions.open(page)
        show()
        shot("song-looking")
        sleeve(cover, Sought.Found(Fixtures.words))
        rule.onNodeWithContentDescription("Cover of Punisher").assertExists()
        shot("song-cover")
        list().performScrollToNode(hasText("Show all lyrics"))
        rule.onNodeWithText("Verse 5", substring = true).assertDoesNotExist()
        shot("song-lyrics")
        tap("Show all lyrics")
        rule.onNodeWithText("Verse 5", substring = true).assertExists()
        list().performScrollToNode(hasText("Show less"))
        shot("song-lyrics-all")
        sleeve(Sought.None, Sought.Found(Lyrics("")))
        list().performScrollToNode(hasText("This song is an instrumental."))
        sleeve(Sought.None, Sought.None)
        rule.onNodeWithText("Nobody has added lyrics", substring = true).assertExists()
        list().performScrollToIndex(0)
        rule.onNodeWithText("No cover found").assertExists()
        shot("song-none")
        sleeve(Sought.Problem("There is no connection. Check it and try again."), Sought.Problem("There is no connection. Check it and try again."))
        rule.onAllNodesWithText("Try again").onFirst().performClick()
        assertEquals("look again", asked.last())
        shot("song-problem")
        // Each can be turned off.
        go { it.copy(tab = Tab.SETTINGS, pages = emptyList()) }
        reach("Lyrics").performClick()
        shot("settings-pages")
        actions.open(page)
        rule.waitForIdle()
        rule.onAllNodesWithText("Lyrics").assertCountEquals(0)
        rule.onAllNodesWithText("Try again").assertCountEquals(1)
        actions.update { it.copy(covers = false) }
        rule.waitForIdle()
        rule.onAllNodesWithText("Try again").assertCountEquals(0)
    }

    @Test fun `lyrics can be searched for a phrase`() {
        val rows = screen.library!!.rows(Shelf.SONGS, Filter(), Order(Sort.PLAYS), Fixtures.today)
        fun hit(name: String, line: String) = Hit(rows.first { it.entry.name == name }, line)
        screen = screen.copy(covered = Covered(1_204, 812, 640))
        show()
        rule.onNodeWithContentDescription("Search lyrics").performClick()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        shot("lyrics-empty")
        rule.onNode(hasSetTextAction()).performTextInput("lamp and a polished floor")
        assertEquals("lamp and a polished floor", screen.place.phrase.text)
        screen = screen.copy(hits = Hits("lamp and a polished floor", 2, listOf(hit("Kyoto", "On a lamp and a polished floor"), hit("Reckoner", "Verse one opens like a door / On a lamp and a polished floor")), listOf(hit("Lovesong", "A lamp on a polished table by the floor of a very long line that goes on for quite some time and then a little more"))))
        shot("lyrics-found")
        rule.onNodeWithText("2 songs").assertExists()
        rule.onNodeWithText("On a lamp and a polished floor").performClick()
        assertEquals(Page.Detail(Shelf.SONGS, rows.first { it.entry.name == "Kyoto" }.entry.key), screen.place.pages.last())
        actions.back()
        screen = screen.copy(hits = Hits("lamp and a polished floor", 0, emptyList(), emptyList()), covered = Covered(1_204, 1_204, 951))
        shot("lyrics-none")
        rule.onNodeWithText("951 of your 1,204 songs", substring = true).assertExists()
        actions.update { it.copy(gatherAll = false) }
        rule.waitForIdle()
        tap("Fetch the lyrics of every song")
        assertTrue(screen.settings.gatherAll)
        // The main list leads here when it finds nothing.
        go { it.copy(pages = emptyList(), plays = View("polished floor")) }
        rule.waitForIdle()
        shot("plays-nothing")
        tap("Look for this in lyrics")
        assertEquals("polished floor", screen.place.phrase.text)
        // Without lyrics there is nothing to search.
        go { it.copy(pages = emptyList()) }
        actions.update { it.copy(lyrics = false) }
        rule.waitForIdle()
        rule.onAllNodesWithText("Look for this in lyrics").assertCountEquals(0)
        rule.onAllNodesWithContentDescription("Search lyrics").assertCountEquals(0)
    }

    @Test fun `similar artists lead from one to the next`() {
        go { it.copy(tab = Tab.ARTISTS) }
        show()
        tap("Phoebe Bridgers")
        shot("artist-explore")
        tap("Explore similar artists")
        rule.onNodeWithText("14 artists, most similar first. 11 new to you.").assertExists()
        rule.onNodeWithText("Björk").assertExists("Accents do not hide that someone is in the library")
        shot("similar")
        tap("New to you")
        rule.onNodeWithText("Radiohead").assertDoesNotExist()
        shot("similar-new")
        tap("Big Thief")
        assertEquals(Page.Similar("Big Thief", "4", "US indie rock band"), screen.place.pages.last())
        rule.onNodeWithText("US indie rock band · New to you").assertExists()
        shot("similar-next")
        tap("Listen on Spotify")
        assertEquals("listen  Big Thief", asked.last())
        tap("Everyone")
        tap("Radiohead")
        assertEquals(4, screen.place.pages.size)
        rule.onNodeWithText("At a Glance").assertExists()
        actions.back()
        rule.waitForIdle()
        tap("Close")
        assertEquals(emptyList<Page>() to Tab.ARTISTS, screen.place.pages to screen.place.tab)
    }

    @Test fun `similar artists say when something is wrong`() {
        val page = Page.Similar("Radiohead")
        go { it.copy(pages = listOf(page)) }
        screen = screen.copy(alike = Alike(page))
        rule.mainClock.autoAdvance = false // The turning circle never rests.
        show()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Looking for similar artists").assertExists()
        screen = screen.copy(alike = Alike(page, problem = "There is no connection. Check it and try again."))
        rule.mainClock.advanceTimeBy(500)
        rule.mainClock.autoAdvance = true
        shot("similar-problem")
        tap("Try again")
        assertEquals("look again", asked.last())
        screen = screen.copy(alike = Alike(page, emptyList()))
        rule.onNodeWithText("Too few people play this artist to say who is similar.").assertExists()
    }

    @Test fun `any number of days can be exported from last fm`() {
        go { it.copy(tab = Tab.SETTINGS) }
        show()
        tap("Export from last.fm")
        shot("export-new")
        reach("Export").assertIsNotEnabled()
        reach("API key").performTextInput(" 0123456789abcdef 0123456789abcdef\n")
        reach("last.fm name").performTextInput("someone")
        reach("From the start of Saturday, Dec 19, 2026, until now.").assertExists()
        rule.onNode(hasSetTextAction() and hasText("Days back")).performScrollTo().performTextReplacement("12 days")
        reach("From the start of Monday, Dec 14, 2026, until now.").assertExists()
        reach("Everything").performClick()
        rule.onNodeWithText("Everything last.fm has.", substring = true).assertExists()
        rule.onNode(hasSetTextAction() and hasText("Days back")).performScrollTo().performTextInput("2")
        rule.waitForIdle()
        reach("Export").performClick()
        val form = ExportForm("someone", "0123456789abcdef0123456789abcdef", 2)
        assertEquals("export $form", asked.last())
        reach("Page 3 of 12").assertExists()
        rule.onNodeWithText("Saved, ending in cdef").assertExists()
        shot("export-busy")
        reach("Stop").performClick()
        screen = screen.copy(export = ExportState(problem = "last.fm does not know this name. Check how it is spelled."))
        rule.waitForIdle()
        shot("export-problem")
        screen = screen.copy(export = ExportState(ready = Exported(form, form.since(Fixtures.today), 312, "recenttracks-someone-1.csv", java.io.File("x"))))
        rule.waitForIdle()
        rule.onNodeWithText("Found 312 plays since Thursday, Dec 24, 2026.").assertExists()
        reach("Save as a CSV file").performClick()
        reach("Add to my plays").performClick()
        assertEquals(listOf("save", "add"), asked.takeLast(2))
        screen = screen.copy(reading = Reading(message = "Added 41 plays. 271 plays were already here."))
        shot("export-ready")
    }

    @Test fun `trends cover any time`() {
        go { it.copy(tab = Tab.TRENDS) }
        show()
        shot("trends")
        reach("Top Artists")
        shot("trends-tops")
        reach("Days of the Week")
        rule.onNodeWithText("Hours of the Day").performScrollTo()
        shot("trends-hours")
        tap("All time")
        rule.waitForIdle()
        reach("Plays Over Time")
        rule.onNodeWithContentDescription("Bar chart. Plays each", substring = true).performTouchInput { click(center) }
        shot("trends-all")
        rule.onAllNodesWithText("See all")[0].performScrollTo().performClick()
        assertEquals(Tab.ARTISTS to View(period = Period.All, cleared = 1), screen.place.tab to screen.place.artists)
        actions.trends(Period.Between("2023-03-01", "2023-09-30"))
        actions.show(Tab.TRENDS)
        rule.waitForIdle()
        shot("trends-dates")
        rule.onNodeWithText("Mar 1, 2023 to Sep 30, 2023").performClick()
        shot("trends-choose")
    }

    @Test fun `the first run says how to begin`() {
        screen = Fixtures.screen(Place(), Screen(Settings(), Place(), Fixtures.today), Library(emptyList(), emptyList(), emptyList(), Plays.NONE, true))
        show(Palette.IVORY)
        shot("welcome")
        tap("Open the export page")
        tap("Choose CSV file")
        assertEquals(listOf(EXPORT_SITE, "choose"), asked)
        screen = screen.copy(reading = Reading(true, 12_000))
        rule.onNodeWithText("Read 12,000 rows").assertExists()
        screen = screen.copy(reading = Reading(message = "This file is empty.", failed = true))
        rule.onNodeWithText("This file is empty.").assertExists()
        reach("Turn on phone listening").performClick()
        assertEquals(Page.Phone, screen.place.pages.single())
    }

    @Test fun `settings, files and the phone`() {
        go { it.copy(tab = Tab.SETTINGS) }
        show()
        shot("settings")
        rule.onNodeWithText("Count versions together").performClick()
        assertFalse(screen.settings.merge)
        tap("YouTube Music")
        assertEquals(ListenIn.YOUTUBE_MUSIC, screen.settings.listenIn)
        reach("Remove every play").performClick()
        tap("Cancel")
        assertTrue(asked.isEmpty())
        reach("Remove every play").performClick()
        tap("Remove")
        assertEquals("remove everything", asked.last())
        shot("settings-end")
        reach("Upload a CSV file").performClick()
        shot("files")
        reach("Save a copy").performClick()
        assertEquals("copy", asked.last())
        rule.onNodeWithContentDescription("Remove recenttracks-someone-1798329600.csv").performScrollTo().performClick()
        shot("files-confirm")
        rule.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick()
        assertEquals("remove 1", asked.last())
        actions.back()
        tap("This phone")
        shot("phone-off")
        reach("Allow access").performClick()
        assertEquals("allow", asked.last())
        screen = screen.copy(phone = PhoneState(true, true, false, listOf(PlayerApp("com.spotify.music", "Spotify", true), PlayerApp("com.google.android.apps.youtube.music", "YouTube Music", true), PlayerApp("com.android.chrome", "Chrome", false))))
        shot("phone-on")
        reach("Chrome").performClick()
        assertTrue(screen.settings.counts("com.android.chrome"))
        val noon = Fixtures.today.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond()
        screen = screen.copy(phone = screen.phone.copy(pause = Pause(noon - 86_400, noon)))
        rule.onNodeWithText("This Phone").performScrollTo()
        shot("phone-paused")
        rule.onNodeWithText("from yesterday at 12:00 PM until today at 12:00 PM", substring = true).assertExists()
        screen = screen.copy(phone = screen.phone.copy(pause = null))
        screen = screen.copy(phone = screen.phone.copy(connected = false))
        rule.onNodeWithText("Start again").assertDoesNotExist()
        screen = screen.copy(phone = screen.phone.copy(stopped = true))
        rule.waitForIdle()
        reach("Start again").performClick()
        assertEquals("wake", asked.last())
        rule.onNodeWithText("This Phone").performScrollTo()
        shot("phone-stopped")
        actions.show(Tab.PLAYS)
        shot("plays-stopped")
        tap("Fix")
        assertEquals(listOf<Page>(Page.Phone), screen.place.pages)
        actions.show(Tab.SETTINGS)
        reach("Sources").performClick()
        shot("sources")
    }

    @Test fun `the widget can be styled`() {
        var config by mutableStateOf(WidgetConfig())
        var done = false
        val l = Fixtures.library
        val facts = WidgetFacts((1..5).map { p -> l.plays.size - p }.map { Recent(l.song(it).name, l.song(it).artist!!, l.time(it)) }, listOf("Khruangbin" to 14, "Björk" to 3), 17, Clock(Fixtures.today, false), Fixtures.today)
        rule.setContent { DecoTheme { WidgetCustomizer(config, facts, { config = it }) { done = true } } }
        tap("Top artists this week")
        tap("Jade")
        assertEquals(WidgetConfig(Contents.TOP, Metal.JADE), config)
        shot("widget-setup")
        tap("Save widget")
        assertTrue(done)
    }

    @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f)
    @Test fun `a small phone with large text`() {
        show(Palette.COPPER)
        shot("small-plays")
        actions.order(Order(listOf(By(Sort.ARTIST), By(Sort.TOTAL), By(Sort.LENGTH))))
        rule.waitForIdle()
        shot("small-plays-by-fields")
        actions.open(Page.Sorting(Tab.PLAYS))
        rule.waitForIdle()
        shot("small-sort-fields")
        actions.back()
        rule.waitForIdle()
        tapTab(Tab.LIBRARY)
        shot("small-library")
        tapTab(Tab.ARTISTS)
        shot("small-artists")
        actions.open(Page.Export)
        shot("small-export")
        actions.back()
        actions.open(Page.Detail(Shelf.SONGS, screen.library!!.entries(Shelf.SONGS).first { it.name == "Kyoto" }.key))
        shot("small-song")
        actions.back()
        actions.searchLyrics("polished floor")
        shot("small-lyrics")
        actions.back()
        actions.open(Page.Similar("Big Thief", "4", "US indie rock band"))
        shot("small-similar")
        actions.back()
        tapTab(Tab.TRENDS)
        shot("small-trends")
        tapTab(Tab.SETTINGS)
        shot("small-settings")
    }
}
