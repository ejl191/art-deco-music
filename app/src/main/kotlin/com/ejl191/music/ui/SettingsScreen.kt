package com.ejl191.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ejl191.music.*

@Composable
private fun PageOf(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)

@Composable
fun SettingsScreen(s: Screen, actions: Actions) = PageOf {
    TabTitle("Settings")
    Panel("Your Plays") {
        LinkRow("Upload a CSV file", "Bring in plays from last.fm, or save a copy of everything here") { actions.open(Page.Files) }
        LinkRow("Export from last.fm", "Pull in your plays from any number of days back") { actions.open(Page.Export) }
        LinkRow("This phone", if (!s.phone.allowed) "Off. Turn it on to add new plays by themselves" else if (s.phone.connected) "On, and listening for new plays" else if (s.phone.stopped) "On, but Android has stopped it. Tap to fix" else "On, and starting") { actions.open(Page.Phone) }
    }
    Panel("Counting") {
        SwitchRow("Count versions together", s.settings.merge, detail = "Remasters, mono and stereo mixes and deluxe editions count as one song. Live versions, remixes and covers stay separate.") { on -> actions.update { it.copy(merge = on) } }
    }
    Panel("Listen Button") { Chips(ListenIn.entries, s.settings.listenIn, { it.label }) { where -> actions.update { it.copy(listenIn = where) } } }
    Panel("Song Pages") {
        SwitchRow("Album art", s.settings.covers) { on -> actions.update { it.copy(covers = on) } }
        SwitchRow("Lyrics", s.settings.lyrics) { on -> actions.update { it.copy(lyrics = on) } }
        Help("These are looked up when you open a song or album, then kept for next time. Only the artist, album and song are sent, to MusicBrainz, the Cover Art Archive and LRCLIB.")
        if (s.settings.lyrics) {
            SwitchRow("Lyrics of every song", s.settings.gatherAll, Modifier.padding(top = 8.dp), detail = "Fetches them ahead of time, so that you can search them. This sends the artist and title of every song to LRCLIB and takes about 3 MB for 1,000 songs.") { on -> actions.update { it.copy(gatherAll = on) } }
            s.covered?.takeIf { it.all > 0 && s.settings.gatherAll }?.let { c -> Column(Modifier.padding(top = 8.dp)) { Progress("Lyrics", c.asked, c.all, "songs") } }
        }
    }
    Panel("Genres and Lengths") {
        SwitchRow("Look these up", s.settings.lookUp) { on -> actions.update { it.copy(lookUp = on) } }
        Help("Your file has no genres or song lengths, so they come from MusicBrainz, a free music database. Only artist names and song titles are sent, never when you played them.")
        val l = s.data.toLookUp
        if (l.allArtists > 0) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Progress("Genres", l.allArtists - l.artists, l.allArtists, "artists")
                Progress("Lengths", l.allSongs - l.songs, l.allSongs, "songs")
            }
            if (s.settings.lookUp && l.artists + l.songs > 0) Help("This runs in the background, most played first. MusicBrainz allows about one question a second, so a long history can take hours.", Modifier.padding(top = 8.dp))
        }
    }
    Panel("Colors") { Chips(Look.entries, s.settings.look, { it.label }) { look -> actions.update { it.copy(look = look) } } }
    Panel("Your Data") {
        var sure by rememberSaveable { mutableStateOf(false) }
        Text(if (s.data.plays == 0) "Plays are kept on this phone, in this app alone." else "${plays(s.data.plays).replaceFirstChar(Char::uppercase)}, kept on this phone, in this app alone.", style = MaterialTheme.typography.bodyMedium)
        if (s.data.plays > 0) TextButton({ sure = true }) { Text("Remove every play") }
        if (sure) Confirm("Remove Every Play?", "This cannot be undone. Plays noted by this phone exist nowhere else unless you have saved a copy.", "Remove", actions::removeEverything) { sure = false }
        LinkRow("Sources", "Where names, genres and fonts come from") { actions.open(Page.Sources) }
    }
}

@Composable
private fun Progress(name: String, done: Int, all: Int, what: String) = Column {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(name, style = MaterialTheme.typography.bodyMedium)
        Text(if (done == all) "All ${number(all)} $what checked" else "${number(done)} of ${number(all)} $what", style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
    }
    LinearProgressIndicator({ if (all == 0) 0f else done.toFloat() / all }, Modifier.fillMaxWidth().padding(top = 4.dp), trackColor = Deco.Line.copy(alpha = 0.4f), drawStopIndicator = {})
}

/** How to make the file, and where to choose it. */
@Composable
fun UploadSteps(s: Screen, actions: Actions) {
    Steps("Open the export page and enter your last.fm name.", "Set the type to Scrobbles and the format to CSV, then save the file.", "Come back here and choose it.")
    TextButton({ actions.web(EXPORT_SITE) }) { Text("Open the export page") }
    TextButton({ actions.open(Page.Export) }) { Text("Or export here, with a last.fm key") }
    val r = s.reading
    MainButton(if (r.busy) "Reading" else "Choose CSV file", enabled = !r.busy, modifier = Modifier.padding(top = 4.dp), onClick = actions::chooseFile)
    if (r.busy) { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp)); Help(if (r.rows == 0) "Opening the file" else "Read ${number(r.rows)} rows", Modifier.padding(top = 6.dp)) }
    r.message?.let { Text(it, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = if (r.failed) Deco.Warning else Deco.Accent) }
}

@Composable
fun FilesScreen(s: Screen, actions: Actions) = PageOf {
    DisposableEffect(Unit) { onDispose(actions::clearReading) }
    PageTitle("Your Files", null, actions::back)
    Panel("Upload a CSV File") {
        UploadSteps(s, actions)
        Help("Upload a newer file whenever you like. Plays that are already here are not counted twice, and gaps are filled in. The file is read on this phone and is not sent anywhere.", Modifier.padding(top = 10.dp))
    }
    if (s.data.uploads.isNotEmpty()) Panel("Uploaded") {
        val clock = rememberClock(s.today)
        var sure by remember { mutableStateOf<Upload?>(null) }
        s.data.uploads.forEach { u ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) { Text(u.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Help("${clock.day(u.time / 1000)}, added ${plays(u.plays)}") }
                TextButton({ sure = u }, Modifier.semantics { contentDescription = "Remove ${u.name}" }) { Text("Remove") }
            }
        }
        sure?.let { u -> Confirm("Remove This File?", "This takes out the ${plays(u.plays)} it added. You can upload it again.", "Remove", { actions.removeUpload(u) }) { sure = null } }
    }
    Panel("Save a Copy") {
        Text("Writes every play to a CSV file, including those noted by this phone. You can open it in a spreadsheet, or upload it here on a new phone.", style = MaterialTheme.typography.bodyMedium)
        TextButton(actions::saveCopy, enabled = s.data.plays > 0) { Text("Save a copy") }
    }
}

@Composable
fun PhoneScreen(s: Screen, actions: Actions) = PageOf {
    PageTitle("This Phone", "Adds new plays by itself", actions::back)
    val p = s.phone
    Panel("Note What I Play") {
        if (p.allowed) {
            Text(if (p.connected) s.playing?.let { "Playing now: ${it.sound.track.title} by ${it.sound.track.artist}, ${counting(it)}" } ?: "On. Play a song and it will appear here." else if (p.stopped) "Android has stopped Deco Music from listening, so new plays are not being added." else "Access is on. Android is starting the listener.", style = MaterialTheme.typography.bodyLarge, color = if (p.stopped) Deco.Warning else Deco.Ink)
            if (p.stopped) {
                Steps("Tap Start again, and give it half a minute.", "If that does not help, open Android's settings below, and turn access off and on again.", "If it keeps stopping, open app info and set battery use to Unrestricted. Some phones stop apps to save power.")
                MainButton("Start again", modifier = Modifier.padding(vertical = 10.dp), onClick = actions::wakeListener)
                TextButton(actions::openAppInfo) { Text("Open app info") }
            }
            p.pause?.let { pause ->
                val clock = rememberClock(s.today)
                fun at(t: Long) = "${clock.day(t).replace("Today", "today").replace("Yesterday", "yesterday")} at ${clock.time(t)}"
                Text("Android paused Deco Music from ${at(pause.from)} until ${at(pause.to)}, so songs from then may be missing. If this happens again, open app info and set battery use to Unrestricted.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Deco.Warning)
                if (!p.stopped) TextButton(actions::openAppInfo) { Text("Open app info") }
            }
            TextButton(actions::allowListening) { Text(if (p.stopped) "Open Android's settings" else "Turn off in Android's settings") }
        } else {
            Text("Android lets an app see what is playing only if you give it notification access.", style = MaterialTheme.typography.bodyMedium)
            MainButton("Allow access", modifier = Modifier.padding(vertical = 10.dp), onClick = actions::allowListening)
            Text("If the switch is gray", style = MaterialTheme.typography.labelLarge)
            Help("Newer Android versions hold this back for apps that did not come from a store. To allow it:")
            Steps("Tap Allow access once, so that Android shows its warning, and close it.", "Open app info below, tap the three dots at the top right, and choose Allow restricted settings.", "Come back and tap Allow access again.")
            TextButton(actions::openAppInfo) { Text("Open app info") }
        }
        Help("Deco Music looks only at the song, artist, album and length that a player shows. It does not read your notifications, and nothing it hears leaves the phone, except names it looks up online.", Modifier.padding(top = 10.dp))
        if (p.allowed) Help("Android lists it as an active app while this is on. That is what keeps Android from pausing it. Stopping it there also stops new plays from being added.", Modifier.padding(top = 8.dp))
    }
    Panel("Apps That Count") {
        val (known, others) = p.apps.partition { it.known }
        known.forEach { app -> SwitchRow(app.name, s.settings.counts(app.id)) { on -> actions.update { it.copy(apps = it.apps + (app.id to on)) } } }
        if (known.isEmpty()) Help("No music player that Deco Music recognizes is installed. Play a song in yours, and it will be listed here.")
        if (others.isNotEmpty()) {
            Text("Also heard on this phone", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
            others.forEach { app -> SwitchRow(app.name, s.settings.counts(app.id)) { on -> actions.update { it.copy(apps = it.apps + (app.id to on)) } } }
        }
        Help("Turn on only one app if two of them report the same song.", Modifier.padding(top = 8.dp))
    }
    Panel("When a Song Counts") {
        Text("The same rule as last.fm: the song is longer than 30 seconds, and you heard half of it or 4 minutes, whichever comes first. Advertisements and podcasts are skipped.", style = MaterialTheme.typography.bodyMedium)
        Help("This sees only what plays on or through this phone. To add what you play elsewhere, upload a newer CSV file. Plays in both are counted once.", Modifier.padding(top = 8.dp))
    }
}

@Composable
fun SourcesScreen(actions: Actions) = PageOf {
    PageTitle("Sources", null, actions::back)
    Panel("Plays") {
        Text("Your plays come from the CSV files you upload, from last.fm if you export from it here, and from the players on this phone. The export page at lastfm.ghan.nl is run by someone else, not by Deco Music or last.fm.", style = MaterialTheme.typography.bodyMedium)
        TextButton({ actions.web(EXPORT_SITE) }) { Text("lastfm.ghan.nl") }
        TextButton({ actions.web("https://www.last.fm/") }) { Text("Powered by AudioScrobbler and Last.fm") }
    }
    Panel("Genres and Lengths") {
        Text("From MusicBrainz, a free database kept by volunteers. Genres are the ones people have voted for on each artist, shared under the Creative Commons Attribution-NonCommercial-ShareAlike 3.0 license. Lengths are those that most releases of a song share, and are in the public domain.", style = MaterialTheme.typography.bodyMedium)
        TextButton({ actions.web("https://musicbrainz.org/") }) { Text("musicbrainz.org") }
    }
    Panel("Similar Artists") {
        Text("From ListenBrainz, a free service by the makers of MusicBrainz where people share what they play. The app sorts its answer so that artists everyone plays do not crowd out the closer ones. It is asked only when you explore similar artists, and is told only which artist that is. Its data is in the public domain.", style = MaterialTheme.typography.bodyMedium)
        TextButton({ actions.web("https://listenbrainz.org/") }) { Text("listenbrainz.org") }
    }
    Panel("Album Art") {
        Text("From the Cover Art Archive, which the Internet Archive and MusicBrainz run together. The covers belong to the artists and labels.", style = MaterialTheme.typography.bodyMedium)
        TextButton({ actions.web("https://coverartarchive.org/") }) { Text("coverartarchive.org") }
    }
    Panel("Lyrics") {
        Text("From LRCLIB, a free service whose users write lyrics down. Searching them happens on this phone, and what you type is not sent anywhere. The words belong to those who wrote the songs.", style = MaterialTheme.typography.bodyMedium)
        TextButton({ actions.web("https://lrclib.net/") }) { Text("lrclib.net") }
    }
    Panel("Fonts") { Text("Limelight, Poiret One and Josefin Sans, under the SIL Open Font License.", style = MaterialTheme.typography.bodyMedium) }
    Help("Deco Music is not affiliated with last.fm, Spotify, YouTube, MusicBrainz, ListenBrainz, the Internet Archive or LRCLIB.")
}
