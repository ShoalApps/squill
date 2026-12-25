package io.github.shoalapps.squill.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.shoalapps.squill.notes.Block
import io.github.shoalapps.squill.notes.CalloutTone
import io.github.shoalapps.squill.notes.Deck
import io.github.shoalapps.squill.notes.Element
import io.github.shoalapps.squill.notes.Graph
import io.github.shoalapps.squill.notes.GraphColours
import io.github.shoalapps.squill.notes.GraphLayout
import io.github.shoalapps.squill.notes.GraphNode
import io.github.shoalapps.squill.notes.Library
import io.github.shoalapps.squill.notes.LinkCut
import io.github.shoalapps.squill.notes.Markdown
import io.github.shoalapps.squill.notes.SLIDE_H
import io.github.shoalapps.squill.notes.SLIDE_W
import io.github.shoalapps.squill.notes.Severed
import io.github.shoalapps.squill.notes.Sketch
import io.github.shoalapps.squill.notes.Slide
import io.github.shoalapps.squill.notes.Tentacle
import io.github.shoalapps.squill.notes.cuttlefish
import io.github.shoalapps.squill.notes.cuttlefishSize
import io.github.shoalapps.squill.notes.readZip
import io.github.shoalapps.squill.notes.severedTentacle
import io.github.shoalapps.squill.notes.tentacle
import java.io.ByteArrayInputStream
import java.util.Base64

class ReadActions(
    val onNote: (String) -> Unit,
    val onUrl: (String) -> Unit,
    val onTag: (String) -> Unit,
    val onTask: (Int) -> Unit,
    val sketch: (String) -> Sketch?,
    val painting: (String) -> ByteArray? = { null },
)

/** A note in reading view. */
@Composable
fun MarkdownPane(text: String, actions: ReadActions, known: (String) -> Boolean, modifier: Modifier = Modifier) {
    val blocks = remember(text) { Markdown.parse(text) }
    val type = MaterialTheme.typography
    val c = MaterialTheme.colorScheme
    SelectionContainer {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { b ->
                when (b) {
                    is Block.Heading -> Rich(b.text, (when (b.level) { 1 -> type.headlineMedium; 2 -> type.titleLarge; 3 -> type.titleMedium; else -> type.titleSmall }).copy(fontWeight = FontWeight.Bold), actions, known, Modifier.padding(top = if (b.level <= 2) 10.dp else 4.dp))
                    is Block.Paragraph -> Rich(b.text, type.bodyLarge, actions, known)
                    is Block.Bullet -> Item(b.indent, "•", b.text, actions, known)
                    is Block.Numbered -> Item(b.indent, "${b.number}.", b.text, actions, known)
                    is Block.Task -> Row(Modifier.padding(start = 16.dp * b.indent), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(b.done, { actions.onTask(b.line) })
                        Rich(b.text, if (b.done) type.bodyLarge.copy(textDecoration = TextDecoration.LineThrough, color = c.onSurfaceVariant) else type.bodyLarge, actions, known, Modifier.weight(1f))
                    }
                    is Block.Quote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        val colour = b.kind?.let { CalloutTone.of(it).colour(c) } ?: c.primary
                        Box(Modifier.width(4.dp).fillMaxHeight().heightIn(min = 24.dp).background(colour, RoundedCornerShape(2.dp)))
                        Column(Modifier.background(c.surfaceContainerLow).weight(1f).padding(12.dp, 6.dp)) {
                        if (b.kind != null) Rich(b.title, type.titleSmall.copy(fontWeight = FontWeight.Bold, color = colour), actions, known)
                        if (b.kind == null || b.body.isNotEmpty()) b.body.split('\n').forEach { Rich(it, if (b.kind == null) type.bodyLarge.copy(fontStyle = FontStyle.Italic) else type.bodyLarge, actions, known) }
                        }
                    }
                    is Block.Code -> Text(b.text, style = type.bodyMedium.copy(fontFamily = FontFamily.Monospace), softWrap = false, modifier = Modifier.fillMaxWidth().background(c.surfaceContainerHigh, RoundedCornerShape(12.dp)).horizontalScroll(rememberScrollState()).padding(12.dp))
                    is Block.Table -> {
                        val cols = (listOf(b.header) + b.rows).maxOf { it.size }
                        Column(Modifier.border(1.dp, c.outlineVariant, RoundedCornerShape(12.dp))) {
                            Row(Modifier.background(c.surfaceContainerHigh)) { for (i in 0 until cols) Box(Modifier.weight(1f).padding(10.dp)) { Rich(b.header.getOrElse(i) { "" }, type.titleSmall, actions, known) } }
                            b.rows.forEach { row ->
                                HorizontalDivider(color = c.outlineVariant)
                                Row { for (i in 0 until cols) Box(Modifier.weight(1f).padding(10.dp)) { Rich(row.getOrElse(i) { "" }, type.bodyMedium, actions, known) } }
                            }
                        }
                    }
                    is Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    is Block.Embed -> {
                        val s = actions.sketch(b.target)
                        // Read once for each change to the folder, not on every keystroke in the note.
                        val bytes = remember(b.target, actions, s == null) { if (s == null) actions.painting(b.target) else null }
                        val picture = remember(bytes) { bytes?.let(::paintingPicture) }
                        if (picture != null) androidx.compose.foundation.Image(picture, b.target, Modifier.fillMaxWidth().heightIn(max = 360.dp))
                        else if (s == null) Text("Missing drawing: ${b.target}", color = c.error, style = type.bodyMedium)
                        else SketchPane(s, Modifier.fillMaxWidth().heightIn(max = 360.dp).aspectRatio(((s.bounds()[2] - s.bounds()[0]) / (s.bounds()[3] - s.bounds()[1])).coerceIn(.5f, 3f), matchHeightConstraintsFirst = false).clip(RoundedCornerShape(12.dp)))
                    }
                }
            }
        }
    }
}

@Composable
private fun Item(indent: Int, mark: String, text: String, actions: ReadActions, known: (String) -> Boolean) {
    Row(Modifier.padding(start = 16.dp * indent)) {
        Text(mark, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
        Rich(text, MaterialTheme.typography.bodyLarge, actions, known, Modifier.weight(1f))
    }
}

@Composable
private fun Rich(text: String, style: TextStyle, actions: ReadActions, known: (String) -> Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val written = c.primary; val unwritten = c.tertiary; val codeBack = c.surfaceContainerHigh
    val marked = c.tertiaryContainer
    val annotated = remember(text, written, unwritten, codeBack, marked) { rich(text, written, unwritten, codeBack, marked, actions, known) }
    Text(annotated, style = style.copy(color = if (style.color == Color.Unspecified) c.onSurface else style.color), modifier = modifier)
}

private fun rich(text: String, written: Color, unwritten: Color, codeBack: Color, marked: Color, actions: ReadActions, known: (String) -> Boolean): AnnotatedString = buildAnnotatedString {
    Markdown.inlines(text).forEach { run ->
        val base = SpanStyle(
            fontWeight = if (run.bold) FontWeight.Bold else null, fontStyle = if (run.italic) FontStyle.Italic else null,
            textDecoration = if (run.strike) TextDecoration.LineThrough else null, fontFamily = if (run.code) FontFamily.Monospace else null,
            background = if (run.highlight) marked else if (run.code) codeBack else Color.Unspecified,
        )
        val note = run.note; val tag = run.tag; val url = run.url
        val link = when {
            note != null -> LinkAnnotation.Clickable("note", TextLinkStyles(base.copy(color = if (known(note)) written else unwritten, textDecoration = TextDecoration.Underline))) { actions.onNote(note) }
            tag != null -> LinkAnnotation.Clickable("tag", TextLinkStyles(base.copy(color = written))) { actions.onTag(tag) }
            url != null -> LinkAnnotation.Clickable("url", TextLinkStyles(base.copy(color = written, textDecoration = TextDecoration.Underline))) { actions.onUrl(url) }
            else -> null
        }
        if (link != null) { pushLink(link); append(run.text); pop() } else withStyle(base) { append(run.text) }
    }
}

private val PaperColour = Color(0xFFFFFBF5)
private fun ink(c: Int, alpha: Float = 1f) = Color(c.toLong() and 0xFFFFFF or 0xFF000000L).copy(alpha = alpha)

/** A drawing, fitted to its space. */
@Composable
fun SketchPane(sketch: Sketch, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.clipToBounds().background(PaperColour)) {
        val b = sketch.bounds()
        val scale = minOf(size.width / (b[2] - b[0]), size.height / (b[3] - b[1])).coerceAtMost(3f)
        val dx = (size.width - (b[2] - b[0]) * scale) / 2f - b[0] * scale
        val dy = (size.height - (b[3] - b[1]) * scale) / 2f - b[1] * scale
        sketch.strokes.forEach { s ->
            val colour = ink(s.colour, if (s.tool == Sketch.HIGHLIGHTER) .4f else 1f)
            if (s.count == 1) { drawCircle(colour, s.size * scale / 2f, Offset(s.x(0) * scale + dx, s.y(0) * scale + dy)); return@forEach }
            val path = Path()
            path.moveTo(s.x(0) * scale + dx, s.y(0) * scale + dy)
            for (i in 1 until s.count) path.lineTo(s.x(i) * scale + dx, s.y(i) * scale + dy)
            drawPath(path, colour, style = Stroke(s.size * scale, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        sketch.texts.forEach { t ->
            drawText(measurer, t.text, Offset(t.x * scale + dx, (t.y - t.size) * scale + dy), TextStyle(color = ink(t.colour), fontSize = (t.size * scale * .75f).sp))
        }
    }
}

/** One slide, at whatever size it's given. */
@Composable
fun SlidePane(slide: Slide, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.aspectRatio(SLIDE_W / SLIDE_H).clipToBounds().background(ink(slide.background))) {
        val unit = maxWidth.value / SLIDE_W
        slide.elements.forEach { e ->
            Box(Modifier.offset((e.x * unit).dp, (e.y * unit).dp).size((e.w * unit).dp, (e.h * unit).dp)) { ElementPane(e, unit) }
        }
    }
}

@Composable
private fun ElementPane(e: Element, unit: Float) {
    when (e.kind) {
        "image" -> {
            val picture = remember(e.image) { runCatching { decodeImage(Base64.getDecoder().decode(e.image.orEmpty())) }.getOrNull() }
            if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        "line" -> Canvas(Modifier.fillMaxSize()) { drawLine(ink(e.colour), Offset.Zero, Offset(size.width, size.height), (e.size / 4f * unit).dp.toPx().coerceAtLeast(1f)) }
        else -> {
            if (e.kind == "rect" || e.kind == "ellipse") Canvas(Modifier.fillMaxSize()) {
                val line = Stroke(2.dp.toPx() * unit.coerceAtLeast(.3f))
                if (e.kind == "rect") { if (e.fill >= 0) drawRect(ink(e.fill)); drawRect(ink(e.colour), style = line) }
                else { if (e.fill >= 0) drawOval(ink(e.fill)); drawOval(ink(e.colour), style = line) }
            } else if (e.fill >= 0) Box(Modifier.fillMaxSize().background(ink(e.fill)))
            if (e.text.isNotEmpty()) Text(
                e.text, color = ink(e.colour), fontSize = (e.size * unit).sp, lineHeight = (e.size * unit * 1.2f).sp,
                fontWeight = if (e.bold) FontWeight.Bold else FontWeight.Normal, fontStyle = if (e.italic) FontStyle.Italic else FontStyle.Normal,
                textAlign = when (e.align) { "center" -> TextAlign.Center; "right" -> TextAlign.End; else -> TextAlign.Start },
                modifier = Modifier.fillMaxWidth().padding((6f * unit).dp),
            )
        }
    }
}

fun decodeImage(bytes: ByteArray): ImageBitmap = org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()

/** A presentation: the slides down the side, the chosen one large. */
@Composable
fun DeckPane(deck: Deck, modifier: Modifier = Modifier) {
    var index by remember(deck) { mutableIntStateOf(0) }
    val c = MaterialTheme.colorScheme
    Row(modifier) {
        Column(Modifier.width(170.dp).fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            deck.slides.forEachIndexed { i, s ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).border(if (i == index) 3.dp else 1.dp, if (i == index) c.primary else c.outlineVariant, RoundedCornerShape(6.dp)).clickable { index = i }) {
                    SlidePane(s, Modifier.fillMaxWidth())
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxSize().background(c.surfaceContainerLow).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            val slide = deck.slides[index.coerceIn(deck.slides.indices)]
            SlidePane(slide, Modifier.fillMaxWidth())
            Text("Slide ${index + 1} of ${deck.slides.size}. Edit slides in CuttleNotes on your phone.", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            if (slide.notes.isNotBlank()) Text(slide.notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        }
    }
}


/** A layered painting's flattened picture. */
fun paintingPicture(bytes: ByteArray): ImageBitmap? = runCatching {
    val files = readZip(ByteArrayInputStream(bytes))
    decodeImage(files["mergedimage.png"] ?: files.getValue("Thumbnails/thumbnail.png"))
}.getOrNull()

/** Every note as a dot and every link as a line. Drag the empty space to look around, scroll to zoom, click a dot to open it. */
@Composable
fun GraphPane(
    library: Library, onOpen: (GraphNode) -> Unit, modifier: Modifier = Modifier,
    onLink: (String, String, (Boolean) -> Unit) -> Unit = { _, _, _ -> },
    onUnlink: (String, String) -> Unit = { _, _ -> },
    onCut: (List<Pair<GraphNode, GraphNode>>, (List<LinkCut>) -> Unit) -> Unit = { _, _ -> },
    onMend: (List<LinkCut>, (Boolean) -> Unit) -> Unit = { _, _ -> },
) {
    var cutting by rememberSaveable { mutableStateOf(false) }
    var cut by remember { mutableStateOf<Pair<List<LinkCut>, String>?>(null) }
    val lastLayout = remember { arrayOfNulls<GraphLayout>(1) }
    var linked by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var showUnwritten by rememberSaveable { mutableStateOf(true) }
    val graph: Graph = remember(library.notes, showUnwritten) { library.graph(showUnwritten) }
    Column(modifier) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Graph", style = MaterialTheme.typography.titleLarge)
            FilterChip(showUnwritten, { showUnwritten = !showUnwritten }, label = { Text("Unwritten notes") })
            if (graph.edges.isNotEmpty() || cutting) FilterChip(cutting, { cutting = !cutting }, label = { Text("Cut links") })
            Text("${graph.nodes.size} notes, ${graph.edges.size} links", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (cutting) "Drag across a tentacle to unlink its notes" else "Drag one note onto another to link them", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            cut?.let { (cuts, words) ->
                Text(words, style = MaterialTheme.typography.labelMedium)
                if (cuts.isNotEmpty()) TextButton(onClick = {
                    onMend(cuts) { whole -> cut = if (whole) null else emptyList<LinkCut>() to "A note has changed since, so its link wasn't put back" }
                }) { Text("Undo") }
            }
            linked?.let { (path, target, words) ->
                Text(words, style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { onUnlink(path, target); linked = null }) { Text("Undo") }
            }
        }
        if (graph.nodes.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No notes to show yet") }
        else GraphCanvas(graph, lastLayout, cutting, onOpen, onCut = { pairs ->
            onCut(pairs) { cuts ->
                linked = null
                if (cuts.isNotEmpty()) cut = cuts to (pairs.singleOrNull()?.let { (a, b) -> "Unlinked ${a.title} and ${b.title}" } ?: "Cut ${pairs.size} links")
            }
        }, onJoin = { from, to ->
            // Dragging a note that isn't written yet links the other way round.
            val (source, destination) = if (from.path != null) from to to else to to from
            val path = source.path
            if (path != null) {
                val target = destination.path?.let { p -> destination.title.takeIf { library.resolver.resolve(it) == p } ?: p.removeSuffix(".md") } ?: destination.title
                onLink(path, target) { changed -> cut = null; linked = if (changed) Triple(path, target, "Linked ${source.title} to ${destination.title}") else null }
            }
        }, Modifier.fillMaxSize())
    }
}

@Composable
private fun GraphCanvas(graph: Graph, last: Array<GraphLayout?>, cutting: Boolean, onOpen: (GraphNode) -> Unit, onCut: (List<Pair<GraphNode, GraphNode>>) -> Unit, onJoin: (GraphNode, GraphNode) -> Unit, modifier: Modifier) {
    // Notes keep their places when the graph changes, so linking two doesn't scramble the rest.
    val layout = remember(graph) { GraphLayout(graph, from = last[0]).also { last[0] = it } }
    var frame by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    // Everything stays in view until you move or zoom it yourself.
    var moved by remember { mutableStateOf(false) }
    var framed by remember { mutableStateOf(false) }
    var settle by remember { mutableIntStateOf(0) }
    var dropOn by remember { mutableIntStateOf(-1) }
    LaunchedEffect(layout, settle) {
        var moving = Float.MAX_VALUE
        var steps = 0
        while ((moving > .05f && steps < 2000) || layout.held >= 0) {
            withFrameNanos { }
            repeat(if (graph.nodes.size > 300) 1 else 3) { moving = layout.step() }
            steps++
            frame++
        }
    }
    val c = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 256)
    // Where each link crossed by the cutter was cut, and the cutter's own trail.
    val struck = remember(graph) { mutableStateMapOf<Int, Float>() }
    val trail = remember { mutableStateListOf<Offset>() }
    val severed = remember { mutableStateListOf<Severed>() }
    LaunchedEffect(severed.size) {
        while (severed.isNotEmpty()) { withFrameNanos { }; severed.removeAll { it.progress() >= 1f }; frame++ }
    }
    fun sever() {
        if (struck.isEmpty()) return
        struck.forEach { (i, where) ->
            val (a, b) = graph.edges[i]
            severed += Severed(graph.nodes[a].id, graph.nodes[b].id, where, linkPhase(i, frame))
        }
        onCut(struck.keys.map { i -> graph.edges[i].let { (a, b) -> graph.nodes[a] to graph.nodes[b] } })
        struck.clear()
    }
    Canvas(
        modifier
            .pointerInput(layout, cutting) {
                if (cutting) {
                    detectDragGestures(
                        onDragStart = { struck.clear(); trail.clear(); trail += it },
                        onDragEnd = { trail.clear(); sever() },
                        onDragCancel = { trail.clear(); struck.clear() },
                    ) { change, _ ->
                        change.consume()
                        val from = trail.lastOrNull() ?: change.previousPosition
                        val to = change.position
                        graph.edges.forEachIndexed { i, (a, b) ->
                            if (i !in struck) Tentacle.crossing(linkPoints(layout, a, b, i, frame, zoom, size.width / 2f + panX, size.height / 2f + panY), from.x, from.y, to.x, to.y)?.let { struck[i] = it }
                        }
                        trail += to
                        if (trail.size > 24) trail.removeAt(0)
                    }
                    return@pointerInput
                }
                fun worldX(x: Float) = (x - size.width / 2f - panX) / zoom
                fun worldY(y: Float) = (y - size.height / 2f - panY) / zoom
                var grabX = 0f; var grabY = 0f
                fun release(join: Boolean) {
                    val held = layout.held
                    if (held < 0) return
                    val target = dropOn
                    layout.held = -1
                    dropOn = -1
                    if (join && target >= 0) onJoin(graph.nodes[held], graph.nodes[target])
                    layout.reheat(); settle++
                }
                detectDragGestures(
                    onDragStart = { at ->
                        layout.nearest(worldX(at.x), worldY(at.y), 26f / zoom)?.let {
                            // Keeps the note where it was grabbed.
                            grabX = layout.x[it] - worldX(at.x); grabY = layout.y[it] - worldY(at.y)
                            layout.held = it; settle++
                        }
                    },
                    onDragEnd = { release(true) },
                    onDragCancel = { release(false) },
                ) { change, drag ->
                    change.consume()
                    if (layout.held >= 0) {
                        val wx = worldX(change.position.x) + grabX; val wy = worldY(change.position.y) + grabY
                        layout.place(layout.held, wx, wy)
                        var best = -1
                        var bestD = (28f / zoom) * (28f / zoom)
                        for (i in layout.x.indices) {
                            if (i == layout.held) continue
                            val d = (layout.x[i] - wx) * (layout.x[i] - wx) + (layout.y[i] - wy) * (layout.y[i] - wy)
                            if (d <= bestD) { best = i; bestD = d }
                        }
                        dropOn = best
                        frame++
                    } else { moved = true; panX += drag.x; panY += drag.y }
                }
            }
            .pointerInput(graph) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll) {
                            val ch = e.changes.first()
                            moved = true
                            zoom = (zoom * if (ch.scrollDelta.y < 0) 1.1f else .9f).coerceIn(.1f, 6f)
                            ch.consume()
                        }
                    }
                }
            }
            .pointerInput(graph, cutting) {
                detectTapGestures { tap ->
                    if (cutting) {
                        // A click on a tentacle cuts it too.
                        graph.edges.indices.map { i ->
                            val (a, b) = graph.edges[i]
                            i to Tentacle.nearest(linkPoints(layout, a, b, i, frame, zoom, size.width / 2f + panX, size.height / 2f + panY), tap.x, tap.y)
                        }.minByOrNull { it.second.first }?.takeIf { it.second.first < 12f }?.let { (i, hit) -> struck[i] = hit.second; sever() }
                        return@detectTapGestures
                    }
                    val px = (tap.x - size.width / 2f - panX) / zoom
                    val py = (tap.y - size.height / 2f - panY) / zoom
                    layout.nearest(px, py, 26f / zoom)?.let { onOpen(graph.nodes[it]) }
                }
            },
    ) {
        frame.let { }
        if (!moved && layout.held < 0) {
            val (z, x, y) = layout.fit(size.width, size.height, 70f)
            // Glides rather than jumps, so a note that was just dropped doesn't seem to leap. Writing these redraws, until it arrives.
            val close = !framed || (kotlin.math.abs(z - zoom) < .002f && kotlin.math.abs(x - panX) < .5f && kotlin.math.abs(y - panY) < .5f)
            zoom = if (close) z else zoom + (z - zoom) * .12f
            panX = if (close) x else panX + (x - panX) * .12f
            panY = if (close) y else panY + (y - panY) * .12f
            framed = true
        }
        val middle = Offset(size.width / 2f + panX, size.height / 2f + panY)
        fun at(i: Int) = Offset(middle.x + layout.x[i] * zoom, middle.y + layout.y[i] * zoom)
        val colours = GraphColours(c.primary, c.background, c.tertiary, c.error)
        val near = zoom.coerceIn(.6f, 1.6f)
        val thick = 9f * near
        // Too many to draw with care, or too small to see it.
        val plain = graph.edges.size > 800 || zoom < .35f
        val apart = severed.associateBy { it.from to it.to }
        graph.edges.forEachIndexed { i, (a, b) ->
            if ((graph.nodes[a].id to graph.nodes[b].id) in apart) return@forEachIndexed
            if (plain) drawLine(if (i in struck) colours.cut else colours.arm, at(a), at(b), 2f)
            else tentacle(linkPoints(layout, a, b, i, frame, zoom, middle.x, middle.y), thick, if (i in struck) colours.cut else colours.arm, colours.sucker.takeIf { zoom > .7f })
        }
        severed.forEach { s ->
            val a = graph.nodes.indexOfFirst { it.id == s.from }
            val b = graph.nodes.indexOfFirst { it.id == s.to }
            if (a >= 0 && b >= 0) severedTentacle(tracePoints(at(a), at(b), s.phase, near), thick, colours.cut, s.at, s.progress())
        }
        val labels = graph.nodes.size <= 120 || zoom > 1.2f
        graph.nodes.forEachIndexed { i, node ->
            val p = at(i)
            if (p.x < -200f || p.y < -60f || p.x > size.width + 200f || p.y > size.height + 60f) return@forEachIndexed
            val radius = cuttlefishSize(node.links) * near
            if (i == dropOn) drawCircle(c.tertiary, radius * 1.4f + 5f, p, style = Stroke(3f))
            if (i == layout.held) drawCircle(c.primary.copy(alpha = .25f), radius * 1.4f + 9f, p)
            if (zoom < .35f) drawCircle(if (node.path != null) c.primary else c.tertiary, radius * .7f, p)
            else cuttlefish(p, radius, colours, node.path != null)
            if (labels) {
                val laid = measurer.measure(node.title, TextStyle(color = if (node.path != null) c.onSurface else c.onSurfaceVariant, fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = 200))
                drawText(laid, topLeft = Offset(p.x - laid.size.width / 2f, p.y + radius * 1.25f + 3f))
            }
        }
        trail.zipWithNext().forEachIndexed { i, (from, to) -> drawLine(c.error, from, to, 4f * (i + 1) / trail.size, StrokeCap.Round) }
    }
}

/** Each link sways out of step with the rest, and only while the graph is moving. */
private fun linkPhase(link: Int, frame: Int) = link * 1.7f + frame * .03f

private fun tracePoints(a: Offset, b: Offset, phase: Float, scale: Float) = Tentacle.trace(a.x, a.y, b.x, b.y, phase, 11f * scale)

/** Where a link runs on the screen, both to draw it and to tell whether the cutter crossed it. */
private fun linkPoints(layout: GraphLayout, a: Int, b: Int, link: Int, frame: Int, zoom: Float, middleX: Float, middleY: Float) = tracePoints(
    Offset(middleX + layout.x[a] * zoom, middleY + layout.y[a] * zoom), Offset(middleX + layout.x[b] * zoom, middleY + layout.y[b] * zoom),
    linkPhase(link, frame), zoom.coerceIn(.6f, 1.6f),
)

/** Orange isn't in the app's own colours, so a light and a dark one stand in, each readable on its background. */
private fun CalloutTone.colour(c: ColorScheme): Color = when (this) {
    CalloutTone.NOTE -> c.primary
    CalloutTone.GOOD -> c.tertiary
    CalloutTone.WARNING -> if (c.surface.luminance() < .5f) Color(0xFFFFB95C) else Color(0xFF8A5100)
    CalloutTone.DANGER -> c.error
}
