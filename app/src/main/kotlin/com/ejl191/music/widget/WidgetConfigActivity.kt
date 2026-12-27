package com.ejl191.music.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ejl191.music.MusicApp
import com.ejl191.music.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result) // Backing out cancels the placement.
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        enableEdgeToEdge()
        val history = (application as MusicApp).history
        setContent {
            val settings by history.settings.collectAsState()
            val palette = remember(settings.look) { settings.look.palette(LocalTime.now()) }
            LaunchedEffect(palette) { window.matchBars(palette) }
            DecoTheme(palette) {
                var config by remember { mutableStateOf(history.widget(id)) }
                val facts by produceState<WidgetFacts?>(null) { value = withContext(Dispatchers.IO) { WidgetFacts.of(history, applicationContext) } }
                facts?.let {
                    WidgetCustomizer(config, it, onChange = { c -> config = c }) {
                        history.putWidget(id, config)
                        MusicWidget.redraw(this, AppWidgetManager.getInstance(this), id)
                        setResult(Activity.RESULT_OK, result)
                        finish()
                    }
                }
            }
        }
    }
}

@Composable
fun WidgetCustomizer(config: WidgetConfig, facts: WidgetFacts, onChange: (WidgetConfig) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val renderer = remember { WidgetRenderer(context) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
            val density = LocalDensity.current.density
            val width = maxWidth.value
            val art = remember(config, facts, width) { renderer.render(facts, config, width, 170f, density).asImageBitmap() }
            Image(art, "Widget preview", Modifier.fillMaxWidth().height(170.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel("Contents") { Chips(Contents.entries, config.contents, { it.label }) { onChange(config.copy(contents = it)) } }
            Panel("Style") {
                Chips(Metal.entries, config.metal, { it.label }) { onChange(config.copy(metal = it)) }
                SwitchRow("Frame", config.frame) { onChange(config.copy(frame = it)) }
                Text("Background ${(config.opacity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Slider(config.opacity, { onChange(config.copy(opacity = it)) })
            }
        }
        MainButton("Save widget", modifier = Modifier.padding(vertical = 12.dp), onClick = onDone)
    }
}
