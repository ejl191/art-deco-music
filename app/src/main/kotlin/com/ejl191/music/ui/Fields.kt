package com.ejl191.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ejl191.music.core.Order
import com.ejl191.music.core.Sort
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<T>, selected: T?, label: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onPick(it) }, { Text(label(it)) }) }
    }

@Composable
fun SwitchRow(label: String, on: Boolean, modifier: Modifier = Modifier, detail: String? = null, onChange: (Boolean) -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(label, style = MaterialTheme.typography.bodyLarge); if (detail != null) Help(detail) }
    Switch(on, null)
}

/** A line that opens another page. */
@Composable
fun LinkRow(title: String, detail: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, style = MaterialTheme.typography.bodyLarge); Help(detail) }
    Text("Open", style = MaterialTheme.typography.labelLarge, color = Deco.Accent)
}

/** Small muted text that explains something. */
@Composable
fun Help(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = Deco.Muted)

@Composable
fun Facts(vararg facts: Pair<String, String?>) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    facts.filter { it.second != null }.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { (label, value) ->
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = Deco.Muted)
                    Text(value!!, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** The main button of a page. */
@Composable
fun MainButton(text: String, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = MaterialTheme.shapes.extraSmall) { Text(text) }

@Composable
fun Steps(vararg steps: String) = steps.forEachIndexed { i, step ->
    Row(Modifier.padding(top = 8.dp)) { Text("${i + 1}", Modifier.width(24.dp), style = MaterialTheme.typography.titleMedium, color = Deco.Accent); Text(step, style = MaterialTheme.typography.bodyMedium) }
}

/** Asks before something that cannot be undone. */
@Composable
fun Confirm(title: String, text: String, yes: String, onYes: () -> Unit, onDone: () -> Unit) = AlertDialog(
    onDone, { TextButton({ onYes(); onDone() }) { Text(yes, color = Deco.Warning) } }, dismissButton = { TextButton(onDone) { Text("Cancel") } },
    title = { Text(title, style = MaterialTheme.typography.titleMedium) }, text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
    shape = MaterialTheme.shapes.extraSmall, containerColor = Deco.Panel, titleContentColor = Deco.Accent, textContentColor = Deco.Ink,
)

/** Search box, ready for typing at once with [focus]. The text is the person's until [cleared] changes, which starts it over with [text]. */
@Composable
fun SearchBox(text: String, cleared: Int, hint: String, focus: Boolean = false, onText: (String) -> Unit, onClear: () -> Unit) {
    val box = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focus) box.requestFocus() }
    var typed by rememberSaveable(cleared) { mutableStateOf(text) }
    val keys = LocalFocusManager.current
    OutlinedTextField(
        typed, { typed = it; onText(it) }, Modifier.fillMaxWidth().focusRequester(box), placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, shape = MaterialTheme.shapes.extraSmall,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keys.clearFocus() },
        trailingIcon = if (typed.isEmpty()) null else ({ TextButton(onClear, Modifier.semantics { contentDescription = "Clear the search" }) { Text("Clear") } }),
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Deco.Panel, unfocusedContainerColor = Deco.Panel),
    )
}

/** A labeled box for one line of text. */
@Composable
fun Entry(label: String, text: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text, onText: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        text, onText, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.extraSmall,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() },
    )
}

/** Says how a list is sorted, and opens a menu to change it. [onMore] opens the page for several fields, as does the button once there are several. */
@Composable
fun SortButton(order: Order, options: List<Sort>, onMore: () -> Unit, onChange: (Order) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    val (sort, falling) = order.first
    TextButton({ if (order.by.size > 1) onMore() else open = true }, Modifier.semantics { contentDescription = "Sorted by ${order.words(full = true)}. Change" }, contentPadding = PaddingValues(horizontal = 4.dp)) {
        Text(order.words(), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Canvas(Modifier.padding(start = 8.dp).size(8.dp, 5.dp)) { drawLine(Deco.Accent, Offset.Zero, Offset(center.x, size.height), 1.5f.dp.toPx()); drawLine(Deco.Accent, Offset(center.x, size.height), Offset(size.width, 0f), 1.5f.dp.toPx()) }
    }
    DropdownMenu(open, { open = false }, containerColor = Deco.Panel, shape = MaterialTheme.shapes.extraSmall, border = androidx.compose.foundation.BorderStroke(1.dp, Deco.Line)) {
        listOf(true, false).forEach { down -> Choice(if (down) sort.falling else sort.up, down == falling) { onChange(Order(sort, down)); open = false } }
        HorizontalDivider(color = Deco.Line)
        options.forEach { s -> Choice(s.label, s == sort) { if (s != sort) onChange(Order(s)); open = false } }
        HorizontalDivider(color = Deco.Line)
        Choice("Sort by several fields", false) { open = false; onMore() }
    }
}

@Composable
private fun Choice(label: String, chosen: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    { Text(label, style = MaterialTheme.typography.bodyLarge) }, onClick, Modifier.semantics { selected = chosen },
    leadingIcon = { Canvas(Modifier.size(10.dp)) { if (chosen) drawIntoCanvas { Glyphs.diamond(it.nativeCanvas, center.x, center.y, size.minDimension / 2, Glyphs.fill(Deco.Accent.toArgb())) } } },
)

/** One line of a list: a name, smaller words under it, and figures at the right, those in [under] each on their own line. */
@Composable
fun ListLine(title: String, detail: String?, figure: String, modifier: Modifier = Modifier, under: String? = null, rank: Int? = null, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().clickable(onClick = onClick).drawBehind { drawLine(Deco.Line.copy(alpha = 0.4f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx() / 2) }.heightIn(min = 56.dp).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (rank != null) Text(number(rank), Modifier.widthIn(min = 32.dp).padding(end = 10.dp), style = MaterialTheme.typography.titleMedium, color = Deco.Accent, maxLines = 1)
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Column(Modifier.widthIn(max = 180.dp), horizontalAlignment = Alignment.End) {
        Text(figure, style = MaterialTheme.typography.bodyMedium, maxLines = 1, textAlign = TextAlign.End)
        if (under != null) Text(under, style = MaterialTheme.typography.bodySmall, color = Deco.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
    }
}

/** A handle at the edge of a long list. Dragging it moves through the whole list and names where it is, such as "March 2014" or "K". */
@Composable
fun BoxScope.FastScroll(list: LazyListState, count: Int, name: (Int) -> String) {
    val shown by remember(count) { derivedStateOf { list.layoutInfo.visibleItemsInfo.size.let { it > 0 && count > it * 4 } } }
    if (!shown) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dragged by remember { mutableStateOf<Float?>(null) }
    var height by remember { mutableIntStateOf(1) }
    val grip = with(density) { 56.dp.toPx() }
    val room = (height - grip).coerceAtLeast(1f)
    /** How far down the list is, from 0 to 1. Read only while placing the handle, so that scrolling does not redraw anything else. */
    fun part() = dragged ?: (list.firstVisibleItemIndex.toFloat() / (count - list.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, 1f)
    BoxWithConstraints(
        Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(28.dp)
            .pointerInput(count, height) {
                detectVerticalDragGestures(onDragStart = { dragged = ((it.y - grip / 2) / room).coerceIn(0f, 1f) }, onDragEnd = { dragged = null }, onDragCancel = { dragged = null }) { change, _ ->
                    change.consume()
                    val to = ((change.position.y - grip / 2) / room).coerceIn(0f, 1f)
                    dragged = to
                    scope.launch { list.scrollToItem((to * (count - 1)).roundToInt()) }
                }
            }.clearAndSetSemantics {}, // Screen readers scroll the list itself.
    ) {
        height = constraints.maxHeight
        Canvas(Modifier.offset { IntOffset(0, (part() * room).roundToInt()) }.size(28.dp, 56.dp)) {
            val x = size.width - 5.dp.toPx()
            drawLine(if (dragged != null) Deco.Accent else Deco.Line, Offset(x, 6.dp.toPx()), Offset(x, size.height - 6.dp.toPx()), 2.dp.toPx())
            drawIntoCanvas { Glyphs.diamond(it.nativeCanvas, x, center.y, 4.5f.dp.toPx(), Glyphs.fill(Deco.Accent.toArgb())) }
        }
    }
    dragged?.let { at ->
        Surface(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(-with(density) { 40.dp.roundToPx() }, (at * room + grip / 2 - with(density) { 20.dp.toPx() }).roundToInt()) },
            shape = MaterialTheme.shapes.extraSmall, color = Deco.Accent, contentColor = Deco.Ground,
        ) { Text(name((at * (count - 1)).roundToInt()), Modifier.padding(horizontal = 14.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium) }
    }
}
