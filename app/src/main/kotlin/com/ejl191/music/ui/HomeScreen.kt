package com.ejl191.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.ejl191.music.*
import com.ejl191.music.Tab
import com.ejl191.music.core.Library
import java.time.LocalDate

/** Everything the screens show. Parts are null until they have been worked out. */
data class Screen(
    val settings: Settings, val place: Place, val today: LocalDate, val library: Library? = null, val plays: PlaysList? = null, val artists: ShelfList? = null, val shelf: ShelfList? = null,
    val trends: Trends? = null, val about: About? = null, val alike: Alike? = null, val data: DataState = DataState(), val phone: PhoneState = PhoneState(), val reading: Reading = Reading(), val playing: Playing? = null,
    val export: ExportState = ExportState(), val exportForm: ExportForm? = null, val sleeve: Sleeve? = null, val covered: Covered? = null, val hits: Hits? = null,
) {
    /** The list on the Artists or Library tab. */
    fun list(tab: Tab) = if (tab == Tab.ARTISTS) artists else shelf
}

@Composable
fun HomeScreen(s: Screen, notice: Notice?, onNoticeShown: (Notice) -> Unit, actions: Actions) {
    val tab = s.place.tab
    val page = s.place.pages.lastOrNull()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        if (notice != null) {
            val answer = snack.showSnackbar(notice.text, if (notice.undo != null) "Undo" else null, duration = SnackbarDuration.Long)
            onNoticeShown(notice)
            if (answer == SnackbarResult.ActionPerformed) notice.undo?.invoke()
        }
    }
    BackHandler(page == null && tab != Tab.PLAYS) { actions.show(Tab.PLAYS) }
    BackHandler(page != null) { actions.back() }
    val kept = rememberSaveableStateHolder()
    val keys = s.place.pages.mapIndexed { i, p -> "$i $p" }
    var held by remember { mutableStateOf(keys) }
    LaunchedEffect(keys) { // A page that has closed opens fresh next time.
        (held - keys.toSet()).forEach(kept::removeState)
        held = keys
    }

    Scaffold(
        containerColor = Deco.Ground,
        snackbarHost = {
            SnackbarHost(snack, if (page != null) Modifier.navigationBarsPadding().imePadding() else Modifier) {
                Snackbar(it, shape = MaterialTheme.shapes.extraSmall, containerColor = Deco.Ink, contentColor = Deco.Ground, actionColor = if (Deco.palette.light) Palette.MIDNIGHT.accent else Palette.IVORY.accent)
            }
        },
        bottomBar = {
            if (page == null) BoxWithConstraints(Modifier.navigationBarsPadding()) {
                val style = MaterialTheme.typography.labelLarge
                val measurer = rememberTextMeasurer()
                // On a small phone with large text the names would not fit, so they all shrink alike.
                val widest = Tab.entries.maxOf { measurer.measure(it.label, style, maxLines = 1, softWrap = false).size.width }
                val fit = ((constraints.maxWidth / Tab.entries.size - with(LocalDensity.current) { 6.dp.roundToPx() }).toFloat() / widest).coerceAtMost(1f)
                TabRow(tab.ordinal, containerColor = Deco.Ground, contentColor = Deco.Accent) {
                    Tab.entries.forEach { t -> Tab(tab == t, { actions.show(t) }, Modifier.height(48.dp)) {
                        Text(t.label, maxLines = 1, softWrap = false, style = style.copy(fontSize = style.fontSize * fit, letterSpacing = if (style.letterSpacing.isSpecified) style.letterSpacing * fit else style.letterSpacing))
                    } }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            @Composable fun Waiting() = CircularProgressIndicator(Modifier.align(Alignment.Center))
            // Each page keeps its place in a list while another is on top of it.
            if (page != null) kept.SaveableStateProvider(keys.last()) {
                when (page) {
                    is Page.Detail -> {
                        val about = s.about?.takeIf { it.row.entry.shelf == page.shelf && it.row.entry.key == page.key }
                        // After a change of settings the same song can go by another key.
                        if (about != null) AboutScreen(about, s, actions) else if (s.library != null && s.library.find(page.shelf, page.key) == null) Gone(actions) else Waiting()
                    }
                    is Page.Similar -> SimilarScreen(page, s, actions)
                    Page.Lyrics -> LyricsScreen(s, actions)
                    is Page.Filters -> FilterScreen(page.tab, s, actions)
                    is Page.Sorting -> SortScreen(page.tab, s, actions)
                    Page.Files -> FilesScreen(s, actions)
                    Page.Export -> s.exportForm?.let { ExportScreen(it, s, actions) } ?: Waiting()
                    Page.Phone -> PhoneScreen(s, actions)
                    Page.Sources -> SourcesScreen(actions)
                }
            } else kept.SaveableStateProvider(tab.name) {
                val empty = s.library?.plays?.size == 0
                when (tab) {
                    Tab.SETTINGS -> SettingsScreen(s, actions)
                    else -> if (empty) WelcomeScreen(s, actions) else when (tab) {
                        Tab.PLAYS -> s.plays?.let { PlaysScreen(it, s, actions) } ?: Waiting()
                        Tab.ARTISTS, Tab.LIBRARY -> s.list(tab)?.let { LibraryScreen(tab, it, s, actions) } ?: Waiting()
                        else -> s.trends?.let { TrendsScreen(it, s, actions) } ?: Waiting()
                    }
                }
            }
        }
    }
}

@Composable
private fun Gone(actions: Actions) = Column(Modifier.fillMaxSize().padding(16.dp)) {
    PageTitle("Not Here", "This is no longer in your library.", actions::back)
}

/** Back button and title at the top of a page. */
@Composable
fun PageTitle(title: String, detail: String?, onBack: () -> Unit, end: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onBack) { Text("Back") }
        end()
    }
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent, textAlign = TextAlign.Center)
    if (!detail.isNullOrEmpty()) Text(detail, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Muted, textAlign = TextAlign.Center)
    Ornament(Modifier.padding(top = 10.dp))
}

/** Title at the top of a tab. */
@Composable
fun TabTitle(title: String) = Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium, color = Deco.Accent, textAlign = TextAlign.Center)
    Ornament(Modifier.padding(top = 8.dp))
}
