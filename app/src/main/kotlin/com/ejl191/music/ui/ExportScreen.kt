package com.ejl191.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ejl191.music.*
import com.ejl191.music.core.LastFm
import java.time.format.DateTimeFormatter

/** Exports plays from last.fm, as many days back as the person likes. Does what the export site does, inside the app. */
@Composable
fun ExportScreen(form: ExportForm, s: Screen, actions: Actions) = Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    DisposableEffect(Unit) { onDispose(actions::clearReading) }
    var name by rememberSaveable { mutableStateOf(form.name) }
    var key by rememberSaveable { mutableStateOf(form.key) }
    var days by rememberSaveable { mutableStateOf(form.days?.toString().orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(form.kind) }
    var changing by rememberSaveable { mutableStateOf(form.key.isEmpty()) }
    val focus = LocalFocusManager.current
    val e = s.export
    PageTitle("Export From last.fm", "Any number of days back", actions::back)
    Panel("Your Key") {
        if (changing) {
            Text("last.fm hands out its data only to people with a key of their own. You need to do this once.", style = MaterialTheme.typography.bodyMedium)
            Steps("Open last.fm's key page and sign in.", "Enter an application name, such as My plays, and a few words of description. The web addresses can stay empty.", "Copy the API key it shows, not the shared secret, and paste it here.")
            TextButton({ actions.web("https://www.last.fm/api/account/create") }) { Text("Open the key page") }
            Entry("API key", key) { key = it.filterNot(Char::isWhitespace) }
            Help("last.fm's terms ask for a Pro account, which is paid, from anyone who uses a key to read plays. The key is sent only to last.fm. It is kept in this app, and in Android's backup of it if you have that on.", Modifier.padding(top = 8.dp))
            TextButton({ actions.web("https://www.last.fm/api/tos") }) { Text("Read the terms") }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Saved, ending in ${key.takeLast(4)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton({ changing = true }) { Text("Change") }
        }
    }
    Panel("What to Export") {
        Entry("last.fm name", name) { name = it }
        Chips(LastFm.Kind.entries, kind, { it.label }, Modifier.padding(top = 10.dp)) { kind = it }
        Entry("Days back", days, Modifier.padding(top = 10.dp), KeyboardType.Number) { days = it.filter(Char::isDigit).take(4) }
        Chips(listOf("1", "7", "30", "90", "365", ""), days, { if (it.isEmpty()) "Everything" else it }, Modifier.padding(top = 6.dp)) { days = it; focus.clearFocus() }
        val asked = ExportForm(name.trim(), key, days.toIntOrNull(), kind)
        Help(asked.since(s.today)?.let { "From the start of ${it.format(DAY)}, until now." } ?: "Everything last.fm has. A long history takes a few minutes. Enter a number for less.", Modifier.padding(vertical = 8.dp))
        if (e.busy) {
            if (e.pages == 0) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator({ e.page.toFloat() / e.pages }, Modifier.fillMaxWidth(), trackColor = Deco.Line.copy(alpha = 0.4f), drawStopIndicator = {})
            Row(verticalAlignment = Alignment.CenterVertically) {
                Help(if (e.pages == 0) "Asking last.fm" else "Page ${number(e.page)} of ${number(e.pages)}", Modifier.weight(1f))
                TextButton(actions::stopExport) { Text("Stop") }
            }
        } else MainButton("Export", enabled = asked.name.isNotEmpty() && asked.key.isNotEmpty()) { focus.clearFocus(); changing = false; actions.export(asked) }
        e.problem?.let { Text(it, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Warning) }
        e.ready?.let { r ->
            val loved = r.form.kind == LastFm.Kind.LOVED
            val what = if (loved) (if (r.count == 1) "1 loved song" else "${number(r.count)} loved songs") else plays(r.count)
            Text("Found $what${r.since?.let { " since ${it.format(DAY)}" }.orEmpty()}.", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyLarge)
            if (r.count > 0) {
                if (!loved) MainButton(if (s.reading.busy) "Adding" else "Add to my plays", enabled = !s.reading.busy, modifier = Modifier.padding(top = 8.dp), onClick = actions::addExport)
                TextButton(actions::saveExport) { Text("Save as a CSV file") }
            }
            s.reading.message?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = if (s.reading.failed) Deco.Warning else Deco.Accent) }
        }
    }
    Help("Plays that are already here are not counted twice, and gaps are filled in. The file has the same columns as the one from lastfm.ghan.nl.")
    TextButton({ actions.web("https://www.last.fm/") }) { Text("Powered by AudioScrobbler and Last.fm") }
}

private val DAY = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy")
