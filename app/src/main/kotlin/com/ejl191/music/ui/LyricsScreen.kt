package com.ejl191.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.music.*
import com.ejl191.music.core.Shelf

/** Finds songs by words in their lyrics, for when a phrase comes to mind but not the song. */
@Composable
fun LyricsScreen(s: Screen, actions: Actions) {
    val view = s.place.phrase
    val hits = s.hits
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(16.dp)) {
        item {
            PageTitle("Search Lyrics", "In the songs you have played", actions::back)
            Spacer(Modifier.height(16.dp))
            SearchBox(view.text, view.cleared, "Words you remember", focus = view.text.isEmpty(), onText = { t -> actions.phrase { it.copy(text = t) } }) { actions.phrase { it.copy(text = "", cleared = it.cleared + 1) } }
        }
        val waiting = hits == null || hits.phrase != view.text && hits.exact.isEmpty() && hits.near.isEmpty()
        when {
            view.text.isBlank() -> item { Help("Type a few words in a row. Small mistakes do not matter.", Modifier.padding(top = 12.dp)) }
            waiting -> item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() } }
            hits!!.exact.isEmpty() && hits.near.isEmpty() -> item {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Not in any of these lyrics", style = MaterialTheme.typography.titleMedium, color = Deco.Accent)
                    Help("Try fewer words, or others from the same line.", Modifier.padding(top = 6.dp))
                }
            }
            else -> {
                if (hits.exact.isNotEmpty()) {
                    item { Heading(if (hits.count == 1) "1 song" else "${number(hits.count)} songs") }
                    items(hits.exact) { Found(it, actions) }
                    if (hits.exact.size < hits.count) item { Help("These are the ${number(hits.exact.size)} you play most. Add a word to find others.", Modifier.padding(top = 10.dp)) }
                }
                if (hits.near.isNotEmpty()) {
                    item { Heading(if (hits.exact.isEmpty()) "Close to what you typed" else "Also close") }
                    items(hits.near) { Found(it, actions) }
                }
            }
        }
        item { Coverage(s, actions) }
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Deco.Accent)

/** A song and the line that was found in it. */
@Composable
private fun Found(hit: Hit, actions: Actions) = Column(
    Modifier.fillMaxWidth().clickable { actions.open(Page.Detail(Shelf.SONGS, hit.row.entry.key)) }
        .drawBehind { drawLine(Deco.Line.copy(alpha = 0.4f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx() / 2) }.padding(vertical = 10.dp),
) {
    Text(hit.line, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
    Row(Modifier.padding(top = 3.dp)) {
        Text("${hit.row.name()} · ${hit.row.entry.artist}", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Help(plays(hit.row.plays))
    }
}

/** Says which songs were not looked through, so that a phrase that is missing here is not taken for wrong. */
@Composable
private fun Coverage(s: Screen, actions: Actions) = Column(Modifier.padding(top = 20.dp)) {
    val c = s.covered ?: return@Column
    val left = c.all - c.asked
    if (!s.settings.gatherAll) {
        Help("Only the ${number(c.words)} songs whose lyrics you have opened can be searched.")
        TextButton({ actions.update { it.copy(gatherAll = true) } }) { Text("Fetch the lyrics of every song") }
    } else if (left > 0) {
        LinearProgressIndicator({ c.asked.toFloat() / c.all }, Modifier.fillMaxWidth(), trackColor = Deco.Line.copy(alpha = 0.4f), drawStopIndicator = {})
        Help("${number(c.asked)} of ${number(c.all)} songs checked so far, and ${number(c.words)} have lyrics. The rest follow in the background, most played first.", Modifier.padding(top = 6.dp))
    } else Help("${number(c.words)} of your ${number(c.all)} songs have lyrics. For the others, nobody has added any, or they are instrumentals.")
}
