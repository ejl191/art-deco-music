package com.ejl191.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ejl191.music.ui.DecoTheme
import com.ejl191.music.ui.HomeScreen
import com.ejl191.music.ui.Screen
import com.ejl191.music.ui.matchBars
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    private val model: MusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by model.settings.collectAsStateWithLifecycle()
            var time by remember { mutableStateOf(LocalTime.now()) }
            LifecycleResumeEffect(Unit) {
                model.checkPhone() // The person may be back from Android's settings.
                val ticking = lifecycleScope.launch {
                    while (true) {
                        time = LocalTime.now()
                        model.today.value = LocalDate.now()
                        delay(60_000)
                    }
                }
                onPauseOrDispose { ticking.cancel() }
            }
            val palette = settings.look.palette(time)
            LaunchedEffect(palette) { window.matchBars(palette) }
            DecoTheme(palette) {
                // Any type, because phones disagree about what type a CSV file is.
                val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::read) }
                val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(model::writeCopy) }
                val createExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(model::writeExport) }
                val actions = remember {
                    object : Actions by model {
                        override fun chooseFile() { runCatching { choose.launch(arrayOf("*/*")) }.onFailure { model.say("This phone has no app for choosing files. Install Files by Google and try again.") } }
                        override fun saveExport() { model.export.value.ready?.let { r -> runCatching { createExport.launch(r.name) }.onFailure { model.say("This phone has no app for saving files. Install Files by Google and try again.") } } }
                        override fun saveCopy() { runCatching { create.launch("deco-music-${LocalDate.now()}.csv") }.onFailure { model.say("This phone has no app for saving files. Install Files by Google and try again.") } }
                    }
                }
                HomeScreen(
                    Screen(
                        settings, model.place.collectAsStateWithLifecycle().value, model.today.collectAsStateWithLifecycle().value,
                        library = model.library.collectAsStateWithLifecycle().value, plays = model.playsList.collectAsStateWithLifecycle().value,
                        artists = model.artistList.collectAsStateWithLifecycle().value, shelf = model.libraryList.collectAsStateWithLifecycle().value, trends = model.trends.collectAsStateWithLifecycle().value,
                        about = model.about.collectAsStateWithLifecycle().value, alike = model.alike.collectAsStateWithLifecycle().value, sleeve = model.sleeve.collectAsStateWithLifecycle().value,
                        covered = model.covered.collectAsStateWithLifecycle().value, hits = model.hits.collectAsStateWithLifecycle().value, data = model.data.collectAsStateWithLifecycle().value,
                        phone = model.phone.collectAsStateWithLifecycle().value, reading = model.reading.collectAsStateWithLifecycle().value,
                        playing = model.playing.collectAsStateWithLifecycle().value,
                        export = model.export.collectAsStateWithLifecycle().value, exportForm = model.exportForm.collectAsStateWithLifecycle().value,
                    ),
                    model.notice.collectAsStateWithLifecycle().value, model::noticeShown, actions,
                )
            }
        }
    }
}
