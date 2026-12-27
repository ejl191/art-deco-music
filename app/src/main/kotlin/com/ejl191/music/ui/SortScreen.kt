package com.ejl191.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ejl191.music.Actions
import com.ejl191.music.Tab
import com.ejl191.music.core.By
import com.ejl191.music.core.Order
import com.ejl191.music.core.Sort

/** The fields a list is sorted by, first to last. Every choice applies at once. */
@Composable
fun SortScreen(tab: Tab, s: Screen, actions: Actions) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    val shelf = s.place.shelf.takeIf { tab == Tab.LIBRARY }
    val by = (if (shelf != null) s.place.order(shelf) else s.place.order).by
    val usual = Order(if (shelf != null) Sort.PLAYS else Sort.DATE)
    fun sort(fields: List<By>) = Order(fields).let { if (shelf != null) actions.orderShelf(shelf, it) else actions.order(it) }

    PageTitle("Sort", shelf?.label ?: "Plays", actions::back) { if (by != usual.by) TextButton({ sort(usual.by) }) { Text("Start over") } }
    Panel("Sort By") {
        by.forEachIndexed { i, field ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Deco.Line.copy(alpha = 0.4f))
            Field(
                i + 1, field, { sort(by.toMutableList().also { it[i] = field.copy(down = !field.down) }) },
                onUp = if (i == 0) null else ({ sort(by.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }),
                onRemove = if (by.size == 1) null else ({ sort(by - field) }),
            )
        }
    }
    val rest = (if (shelf != null) Sort.forShelf(shelf) else Sort.forPlays) - by.map { it.sort }.toSet()
    if (rest.isNotEmpty()) Panel("Then By") {
        Help("Tap a field to add it. It puts lines in order where the fields above are the same, such as the same artist or the same day.")
        Chips(rest, null, { it.label }, Modifier.padding(top = 8.dp)) { sort(by + By(it)) }
    }
    ShowButton(tab, s, actions)
}

@Composable
private fun Field(place: Int, field: By, onTurn: () -> Unit, onUp: (() -> Unit)?, onRemove: (() -> Unit)?) = Row {
    val label = field.sort.label
    Text("$place", Modifier.width(28.dp).padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = Deco.Accent)
    Column(Modifier.weight(1f)) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            if (onUp != null) TextButton(onUp, Modifier.semantics { contentDescription = "Move $label up" }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Up") }
            if (onRemove != null) TextButton(onRemove, Modifier.semantics { contentDescription = "Remove $label" }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Remove") }
        }
        Chips(listOf(field.sort.down, !field.sort.down), field.down, { if (it) field.sort.falling else field.sort.up }) { if (it != field.down) onTurn() }
    }
}
