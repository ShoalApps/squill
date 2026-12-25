@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.shoalapps.squill.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Every note as a cuttlefish, every link as a tentacle. Drag and pinch to look around; tap a note to open it. */
@Composable
fun GraphScreen(
    library: Library, focus: String?, onClearFocus: () -> Unit,
    onLink: (String, String, (Boolean) -> Unit) -> Unit = { _, _, _ -> },
    onUnlink: (String, String) -> Unit = { _, _ -> },
    onCut: (List<Pair<GraphNode, GraphNode>>, (List<LinkCut>) -> Unit) -> Unit = { _, _ -> },
    onMend: (List<LinkCut>, (Boolean) -> Unit) -> Unit = { _, _ -> },
    onOpen: (GraphNode) -> Unit, onSettings: () -> Unit,
) {
    var cutting by rememberSaveable { mutableStateOf(false) }
    if (cutting) androidx.activity.compose.BackHandler { cutting = false }
    val snackbars = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val lastLayout = remember { arrayOfNulls<GraphLayout>(1) }
    var showUnwritten by rememberSaveable { mutableStateOf(true) }
    val graph = remember(library.notes, showUnwritten, focus) {
        library.graph(showUnwritten).let { if (focus != null) it.around(focus) else it }
    }
    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbars) },
        topBar = {
            TopAppBar(
                title = { Text(focus?.substringAfterLast('/')?.removeSuffix(".md") ?: "Graph", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(showUnwritten, { showUnwritten = !showUnwritten }, label = { Text("Unwritten notes") })
                if (graph.edges.isNotEmpty() || cutting) FilterChip(
                    cutting, { cutting = !cutting }, label = { Text("Cut links") },
                    leadingIcon = { Icon(androidx.compose.ui.res.painterResource(io.github.shoalapps.squill.R.drawable.ic_cut), null, Modifier.size(18.dp)) },
                )
                if (focus != null) FilterChip(true, onClearFocus, label = { Text("Just this note") })
            }
            if (graph.nodes.size > 1) Text(if (cutting) "Swipe across a tentacle to unlink its notes" else "Drag one note onto another to link them", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            if (graph.nodes.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No notes to show yet") }
            } else {
                GraphCanvas(graph, lastLayout, cutting, onOpen, onCut = { pairs ->
                    onCut(pairs) { cuts ->
                        if (cuts.isNotEmpty()) scope.launch {
                            snackbars.currentSnackbarData?.dismiss()
                            val words = pairs.singleOrNull()?.let { (a, b) -> "Unlinked ${a.title} and ${b.title}" } ?: "Cut ${pairs.size} links"
                            if (snackbars.showSnackbar(words, actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Long) == androidx.compose.material3.SnackbarResult.ActionPerformed) onMend(cuts) { whole ->
                                if (!whole) scope.launch { snackbars.showSnackbar("A note has changed since, so its link wasn't put back") }
                            }
                        }
                    }
                }, onJoin = { from, to ->
                    // Dragging a note that isn't written yet links the other way round.
                    val (source, destination) = if (from.path != null) from to to else to to from
                    val path = source.path
                    if (path != null) {
                        val target = destination.path?.let { p -> destination.title.takeIf { library.resolver.resolve(it) == p } ?: p.removeSuffix(".md") } ?: destination.title
                        onLink(path, target) { changed ->
                            scope.launch {
                                snackbars.currentSnackbarData?.dismiss()
                                if (!changed) snackbars.showSnackbar("Those notes are already linked")
                                else if (snackbars.showSnackbar("Linked ${source.title} to ${destination.title}", actionLabel = "Undo") == androidx.compose.material3.SnackbarResult.ActionPerformed) onUnlink(path, target)
                            }
                        }
                    }
                }, Modifier.fillMaxSize())
            }
        }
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
        while (moving > .05f || layout.held >= 0) {
            withFrameNanos { }
            // More steps per frame early on, so it opens up quickly. Big graphs get fewer.
            repeat(if (graph.nodes.size > 300) 1 else 2) { moving = layout.step() }
            frame++
        }
    }
    // Where each link crossed by the cutter was cut, and the cutter's own trail.
    val struck = remember(graph) { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
    val trail = remember { androidx.compose.runtime.mutableStateListOf<Offset>() }
    val severed = remember { androidx.compose.runtime.mutableStateListOf<Severed>() }
    LaunchedEffect(severed.size) {
        while (severed.isNotEmpty()) { withFrameNanos { }; severed.removeAll { it.progress() >= 1f }; frame++ }
    }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val c = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val labelStyle = TextStyle(color = c.onSurface, fontSize = 12.sp)
    val mutedStyle = TextStyle(color = c.onSurfaceVariant, fontSize = 11.sp)
    Canvas(
        modifier
            .semantics { contentDescription = "Graph of ${graph.nodes.size} notes and ${graph.edges.size} links" }
            .pointerInput(layout, cutting) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val middleX = size.width / 2f
                    val middleY = size.height / 2f
                    fun worldX(x: Float) = (x - middleX - panX) / zoom
                    fun worldY(y: Float) = (y - middleY - panY) / zoom
                    val slop = viewConfiguration.touchSlop
                    val grabbed = if (cutting) null else layout.nearest(worldX(down.position.x), worldY(down.position.y), 28.dp.toPx() / zoom)
                    fun strike(from: Offset, to: Offset) = graph.edges.forEachIndexed { i, (a, b) ->
                        if (i in struck) return@forEachIndexed
                        val points = linkPoints(layout, a, b, i, frame, zoom, middleX + panX, middleY + panY, density)
                        Tentacle.crossing(points, from.x, from.y, to.x, to.y)?.let {
                            struck[i] = it
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        }
                    }
                    struck.clear(); trail.clear()
                    // Keeps the note where it was grabbed, rather than jumping to the middle of the finger.
                    val grabX = if (grabbed != null) layout.x[grabbed] - worldX(down.position.x) else 0f
                    val grabY = if (grabbed != null) layout.y[grabbed] - worldY(down.position.y) else 0f
                    var dragging = false
                    var pinched = false
                    var lastSpan = 0f
                    var lastX = down.position.x
                    var lastY = down.position.y
                    if (grabbed != null) { layout.held = grabbed; settle++ }
                    while (true) {
                        val e = awaitPointerEvent()
                        val live = e.changes.filter { it.pressed }
                        if (live.isEmpty()) {
                            trail.clear()
                            if (cutting && !pinched) {
                                // A tap on a tentacle cuts it too.
                                if (!dragging) graph.edges.indices.map { i ->
                                    val (a, b) = graph.edges[i]
                                    i to Tentacle.nearest(linkPoints(layout, a, b, i, frame, zoom, middleX + panX, middleY + panY, density), down.position.x, down.position.y)
                                }.minByOrNull { it.second.first }?.takeIf { it.second.first < 20.dp.toPx() }?.let { (i, hit) -> struck[i] = hit.second }
                                if (struck.isNotEmpty()) {
                                    struck.forEach { (i, where) ->
                                        val (a, b) = graph.edges[i]
                                        severed += Severed(graph.nodes[a].id, graph.nodes[b].id, where, linkPhase(i, frame))
                                    }
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    onCut(struck.keys.map { i -> graph.edges[i].let { (a, b) -> graph.nodes[a] to graph.nodes[b] } })
                                }
                            }
                            struck.clear()
                            if (grabbed != null) {
                                layout.held = -1
                                val target = dropOn
                                dropOn = -1
                                if (!dragging && !pinched) onOpen(graph.nodes[grabbed])
                                else if (target >= 0) onJoin(graph.nodes[grabbed], graph.nodes[target])
                                layout.reheat(); settle++
                            }
                            break
                        }
                        if (live.size >= 2) {
                            // A second finger always means pinch, even if the first was on a note.
                            pinched = true
                            struck.clear(); trail.clear()
                            if (layout.held >= 0) { layout.held = -1; dropOn = -1; layout.reheat(); settle++ }
                            val a = live[0].position; val b = live[1].position
                            val span = kotlin.math.hypot(b.x - a.x, b.y - a.y)
                            val cx = (a.x + b.x) / 2f; val cy = (a.y + b.y) / 2f
                            if (lastSpan > 0f) {
                                val next = (zoom * span / lastSpan).coerceIn(.05f, 5f)
                                panX = cx - middleX - (cx - middleX - panX) * (next / zoom) + cx - lastX
                                panY = cy - middleY - (cy - middleY - panY) * (next / zoom) + cy - lastY
                                zoom = next
                                moved = true
                            }
                            lastSpan = span; lastX = cx; lastY = cy
                        } else {
                            val p = live[0].position
                            if (!dragging && kotlin.math.hypot(p.x - down.position.x, p.y - down.position.y) > slop) dragging = true
                            if (dragging) {
                                if (layout.held >= 0) {
                                    val wx = worldX(p.x) + grabX; val wy = worldY(p.y) + grabY
                                    layout.place(layout.held, wx, wy)
                                    val over = closestOther(layout, layout.held, wx, wy, 36.dp.toPx() / zoom)
                                    if (over >= 0 && over != dropOn) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    dropOn = over
                                    frame++
                                } else if (cutting) {
                                    if (!pinched) {
                                        strike(trail.lastOrNull() ?: down.position, p)
                                        if (trail.isEmpty()) trail += down.position
                                        trail += p
                                        if (trail.size > 24) trail.removeAt(0)
                                    }
                                } else if (lastSpan == 0f) {
                                    panX += p.x - lastX; panY += p.y - lastY
                                    moved = true
                                }
                            }
                            lastSpan = 0f; lastX = p.x; lastY = p.y
                        }
                        e.changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        frame.let { } // Redraw as the layout moves.
        if (!moved && layout.held < 0) {
            val (z, x, y) = layout.fit(size.width, size.height, 56.dp.toPx())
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
        val thick = 7.dp.toPx() * near
        // Too many to draw with care, or too small to see it.
        val plain = graph.edges.size > 400 || zoom < .35f
        val apart = severed.associateBy { it.from to it.to }
        graph.edges.forEachIndexed { i, (a, b) ->
            if ((graph.nodes[a].id to graph.nodes[b].id) in apart) return@forEachIndexed
            if (plain) drawLine(if (i in struck) colours.cut else colours.arm, at(a), at(b), strokeWidth = 2.dp.toPx())
            else tentacle(linkPoints(layout, a, b, i, frame, zoom, middle.x, middle.y, density), thick, if (i in struck) colours.cut else colours.arm, colours.sucker.takeIf { zoom > .7f })
        }
        severed.forEach { s ->
            val a = graph.nodes.indexOfFirst { it.id == s.from }
            val b = graph.nodes.indexOfFirst { it.id == s.to }
            if (a >= 0 && b >= 0) severedTentacle(tracePoints(at(a), at(b), s.phase, near * density), thick, colours.cut, s.at, s.progress())
        }
        val labels = graph.nodes.size <= 60 || zoom > 1.2f
        val labelWidth = 130.dp.roundToPx()
        graph.nodes.forEachIndexed { i, node ->
            val p = at(i)
            if (p.x < -200f || p.y < -60f || p.x > size.width + 200f || p.y > size.height + 60f) return@forEachIndexed
            val radius = (9f + 1.3f * node.links.coerceAtMost(12)).dp.toPx() * near
            if (i == dropOn) drawCircle(c.tertiary, radius * 1.4f + 6.dp.toPx(), p, style = Stroke(3.dp.toPx()))
            if (i == layout.held) drawCircle(c.primary.copy(alpha = .25f), radius * 1.4f + 10.dp.toPx(), p)
            if (zoom < .35f) drawCircle(if (node.path != null) c.primary else c.tertiary, radius * .7f, p)
            else cuttlefish(p, radius, colours, node.path != null)
            if (labels) {
                val laid = measurer.measure(
                    node.title, if (node.path != null) labelStyle else mutedStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = labelWidth),
                )
                drawText(laid, topLeft = Offset(p.x - laid.size.width / 2f, p.y + radius * 1.25f + 3.dp.toPx()))
            }
        }
        trail.zipWithNext().forEachIndexed { i, (from, to) -> drawLine(c.error, from, to, strokeWidth = 4.dp.toPx() * (i + 1) / trail.size, cap = androidx.compose.ui.graphics.StrokeCap.Round) }
    }
}

/** Each link sways out of step with the rest, and only while the graph is moving. */
private fun linkPhase(link: Int, frame: Int) = link * 1.7f + frame * .03f

private fun tracePoints(a: Offset, b: Offset, phase: Float, scale: Float) = Tentacle.trace(a.x, a.y, b.x, b.y, phase, 11f * scale)

/** Where a link runs on the screen, both to draw it and to tell whether the cutter crossed it. */
private fun linkPoints(layout: GraphLayout, a: Int, b: Int, link: Int, frame: Int, zoom: Float, middleX: Float, middleY: Float, density: Float) = tracePoints(
    Offset(middleX + layout.x[a] * zoom, middleY + layout.y[a] * zoom), Offset(middleX + layout.x[b] * zoom, middleY + layout.y[b] * zoom),
    linkPhase(link, frame), zoom.coerceIn(.6f, 1.6f) * density,
)

private fun closestOther(layout: GraphLayout, skip: Int, x: Float, y: Float, within: Float): Int {
    var best = -1
    var bestD = within * within
    for (i in layout.x.indices) {
        if (i == skip) continue
        val d = (layout.x[i] - x) * (layout.x[i] - x) + (layout.y[i] - y) * (layout.y[i] - y)
        if (d <= bestD) { best = i; bestD = d }
    }
    return best
}
