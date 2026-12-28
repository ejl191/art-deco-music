package com.ejl191.music.ui

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ejl191.music.Page
import com.ejl191.music.Sought
import com.ejl191.music.core.Lyrics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The cover and lyrics of what is open. A part is null when it is turned off or does not apply. */
class Sleeve(val of: Page.Detail, val cover: Sought<ImageBitmap>?, val lyrics: Sought<Lyrics>?)

/** An album cover in a stepped brass frame. The frame is there from the start, so nothing below it moves when the picture arrives. */
@Composable
fun Cover(cover: Sought<ImageBitmap>, name: String, onAgain: () -> Unit) = Box(Modifier.fillMaxWidth(), Alignment.Center) {
    Box(
        Modifier.widthIn(max = 264.dp).fillMaxWidth().aspectRatio(1f).drawBehind {
            val path = Glyphs.steppedFrame(RectF(1f, 1f, size.width - 1f, size.height - 1f), 5.dp.toPx()).asComposePath()
            drawPath(path, Deco.Panel)
            drawPath(path, Deco.Line, style = Stroke(1.dp.toPx()))
        }.padding(12.dp), Alignment.Center,
    ) {
        when (cover) {
            is Sought.Found -> Image(cover.it, "Cover of $name", Modifier.fillMaxSize())
            Sought.Looking -> CircularProgressIndicator()
            Sought.None -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Fan(Modifier.weight(1f, fill = false).padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.6f))
                Help("No cover found", Modifier.padding(top = 12.dp))
            }
            is Sought.Problem -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(cover.text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                TextButton(onAgain) { Text("Try again") }
            }
        }
    }
}

/** Rays of a rising sun, where a cover is missing. */
@Composable
private fun Fan(modifier: Modifier) = Canvas(modifier) {
    val base = Offset(center.x, size.height)
    val reach = minOf(size.width / 2, size.height)
    for (i in 0..12) {
        val angle = PI * i / 12
        val way = Offset(-cos(angle).toFloat(), -sin(angle).toFloat())
        drawLine(Deco.Line, base + way * (reach * 0.3f), base + way * (reach * if (i % 2 == 0) 1f else 0.8f), 1.dp.toPx())
    }
    for (r in listOf(0.18f, 0.3f)) drawArc(Deco.Accent, 180f, 180f, false, base - Offset(reach * r, reach * r), androidx.compose.ui.geometry.Size(reach * r * 2, reach * r * 2), style = Stroke(1.5f.dp.toPx()))
}

/** The words of a song, the first few lines until the person asks for the rest. */
@Composable
fun LyricsPanel(lyrics: Sought<Lyrics>, onAgain: () -> Unit) = Panel("Lyrics") {
    var all by rememberSaveable { mutableStateOf(false) }
    when (lyrics) {
        Sought.Looking -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Help("Looking for the lyrics", Modifier.padding(start = 12.dp)) }
        Sought.None -> Text("Nobody has added lyrics for this song yet.", style = MaterialTheme.typography.bodyMedium)
        is Sought.Problem -> { Text(lyrics.text, style = MaterialTheme.typography.bodyMedium); TextButton(onAgain) { Text("Try again") } }
        is Sought.Found -> if (lyrics.it.text.isEmpty()) Text("This song is an instrumental.", style = MaterialTheme.typography.bodyMedium) else {
            val lines = lyrics.it.text.lines()
            val long = lines.size > 12
            Text(if (all || !long) lyrics.it.text else lines.take(8).joinToString("\n").trimEnd(), style = MaterialTheme.typography.bodyLarge)
            if (long) TextButton({ all = !all }) { Text(if (all) "Show less" else "Show all lyrics") }
            Help("From LRCLIB, where listeners write lyrics down. They can have mistakes.", Modifier.padding(top = 8.dp))
        }
    }
}
