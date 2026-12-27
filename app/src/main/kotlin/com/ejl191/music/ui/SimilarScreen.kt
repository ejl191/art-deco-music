package com.ejl191.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.music.Actions
import com.ejl191.music.Page
import com.ejl191.music.core.Shelf
import com.ejl191.music.plays

/** Artists similar to one, who may be new to the person. Each leads on to more. */
@Composable
fun SimilarScreen(page: Page.Similar, s: Screen, actions: Actions) {
    @Composable fun Top() = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle(page.name, if (page.mbid == null) "Similar artists" else listOf(page.about, "New to you").filter(String::isNotEmpty).joinToString(" · "), actions::back) {
            // After a few steps from artist to artist, Back alone would be a long way home.
            if (s.place.pages.count { it is Page.Similar } > 1) TextButton({ actions.show(s.place.tab) }) { Text("Close") }
        }
        if (page.mbid != null) ListenButton("", page.name, s, actions)
    }
    val alike = s.alike?.takeIf { it.page == page }
    val found = alike?.artists
    if (found.isNullOrEmpty()) Column(Modifier.fillMaxSize().padding(16.dp)) {
        Top()
        Column(Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            if (found == null && alike?.problem == null) {
                CircularProgressIndicator()
                Help("Looking for similar artists")
            } else {
                Text(alike?.problem ?: "Too few people play this artist to say who is similar.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                if (alike?.problem != null) TextButton(actions::lookAgain) { Text("Try again") }
            }
        }
    } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        val new = found.filter { it.row == null }
        item {
            Top()
            if (page.mbid != null) Text("Similar Artists", Modifier.fillMaxWidth().padding(top = 24.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Deco.Accent, textAlign = TextAlign.Center)
            Chips(listOf(false, true), s.place.newOnly, { if (it) "New to you" else "Everyone" }, Modifier.padding(top = 16.dp), actions::newOnly)
            Help(if (s.place.newOnly) "${artists(new.size)} you have not played, most similar first" else "${artists(found.size)}, most similar first. ${if (new.size == found.size) "All" else number(new.size)} new to you.", Modifier.padding(vertical = 8.dp))
        }
        items(if (s.place.newOnly) new else found, { it.artist.mbid }) { a ->
            if (a.row != null) ListLine(a.row.name(), a.row.detail(), plays(a.row.plays)) { actions.open(Page.Detail(Shelf.ARTISTS, a.row.entry.key)) }
            else ListLine(a.artist.name, a.artist.about, if (s.place.newOnly) "" else "New") { actions.open(Page.Similar(a.artist.name, a.artist.mbid, a.artist.about)) }
        }
        item { Help("From ListenBrainz, which compares what its listeners play in one sitting.", Modifier.padding(top = 16.dp)) }
    }
}

private fun artists(n: Int) = if (n == 1) "1 artist" else "${number(n)} artists"
