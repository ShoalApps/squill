package io.github.shoalapps.squill.notes

/** What links to what, worked out from the text of the notes. */
object Links {
    /** The note names a text links to, and its tags. Code doesn't count. */
    fun scan(text: String): Pair<List<String>, List<String>> {
        val links = mutableListOf<String>()
        val tags = mutableListOf<String>()
        fun read(line: String) {
            Markdown.inlines(line).forEach { run ->
                run.note?.let { links += it }
                run.tag?.let { tags += it }
            }
        }
        Markdown.parse(text).forEach { b ->
            when (b) {
                is Block.Heading -> read(b.text)
                is Block.Paragraph -> read(b.text)
                is Block.Bullet -> read(b.text)
                is Block.Numbered -> read(b.text)
                is Block.Task -> read(b.text)
                is Block.Quote -> read(b.text)
                is Block.Table -> (b.header + b.rows.flatten()).forEach(::read)
                is Block.Code, is Block.Rule, is Block.Embed -> Unit
            }
        }
        return links.distinct() to tags.distinct()
    }

    /** Takes off a #heading and any .md, so that a link's target can be matched against note names. */
    internal fun clean(target: String) = target.substringBefore('#').trim().removeSuffix(".md").replace(upwards, "").trim('/')

    /** Other apps write links from the note's own folder, such as ../Ideas/Boats. */
    private val upwards = Regex("^(\\.{1,2}/)+")

    /** The note a link means. Build a [Resolver] instead when looking up many. */
    fun resolve(target: String, paths: Collection<String>): String? = Resolver(paths).resolve(target)

    /**
     * Works out what links mean, in constant time however many notes there are. A full path wins;
     * otherwise the name alone, and if two folders both have that name, the one nearest the top
     * (as in Obsidian).
     */
    class Resolver(paths: Collection<String>) {
        private val byPath = HashMap<String, String>(paths.size * 2)
        private val byName = HashMap<String, MutableList<String>>(paths.size * 2)

        init {
            paths.forEach { path ->
                byPath[path.lowercase()] = path
                byName.getOrPut(path.substringAfterLast('/').removeSuffix(".md").lowercase()) { mutableListOf() } += path
            }
            byName.values.forEach { list -> list.sortWith(compareBy({ it.count { c -> c == '/' } }, { it })) }
        }

        fun resolve(target: String): String? {
            val wanted = clean(target)
            if (wanted.isEmpty()) return null
            byPath["${wanted.lowercase()}.md"]?.let { return it }
            val same = byName[wanted.substringAfterLast('/').lowercase()] ?: return null
            if ("/" !in wanted) return same.firstOrNull()
            return same.firstOrNull { it.removeSuffix(".md").endsWith("/$wanted", ignoreCase = true) }
        }
    }

    /** Points links in [text] at a note's new name, leaving code, headings and aliases alone. */
    fun retarget(text: String, oldPath: String, newPath: String, paths: Collection<String>): String =
        LinkMoves(mapOf(oldPath to newPath), paths).apply(text)

    /** The text with a link to [target] added at the end, unless it already links there. */
    fun addLink(text: String, target: String, resolver: Resolver? = null): String {
        val wanted = resolver?.resolve(target)
        if (scan(text).first.any { it.equals(target, ignoreCase = true) || (wanted != null && resolver.resolve(it) == wanted) }) return text
        val body = text.trimEnd()
        return (if (body.isEmpty()) "" else "$body\n\n") + "[[$target]]\n"
    }

    /** Takes back a link [addLink] just added. */
    fun removeLink(text: String, target: String): String {
        val link = "[[$target]]\n"
        if (!text.endsWith(link)) return text
        return text.removeSuffix(link).trimEnd().let { if (it.isEmpty()) "" else "$it\n" }
    }

    /**
     * Takes out every link to [to]. The words of a link in a sentence stay, as only the link was unwanted, but a link
     * standing by itself at the end of a note, which is what linking in the graph adds, goes altogether.
     */
    fun cut(text: String, to: GraphNode, resolver: Resolver): String {
        fun meant(target: String): Boolean {
            val path = resolver.resolve(target)
            return if (path != null) path == to.path else to.path == null && to.id == "unwritten:${target.substringBefore('#').trim().removeSuffix(".md").lowercase()}"
        }
        val lines = text.split('\n').toMutableList()
        val fenced = codeRanges(text)
        var at = lines.size - 1
        var start = text.length + 1
        while (at >= 0) {
            start -= lines[at].length + 1
            val line = lines[at].trim()
            if (line.isNotEmpty()) {
                val link = alone.matchEntire(line) ?: break
                if (fenced.any { start in it } || (at > 0 && lines[at - 1].isNotBlank())) break
                if (meant(link.groupValues[1])) {
                    lines.removeAt(at)
                    if (at > 0) { at--; start -= lines[at].length + 1; lines.removeAt(at) }
                }
            }
            at--
        }
        val kept = lines.joinToString("\n").let { if (it == text) it else it.trimEnd().let { t -> if (t.isEmpty()) "" else "$t\n" } }
        val code = codeRanges(kept)
        val wiki = wikiAny.replace(kept) { m ->
            if (code.any { m.range.first in it } || escaped(kept, m.range.first) || !meant(m.groupValues[1])) m.value
            else m.groupValues[2].removePrefix("|").trim().ifEmpty { m.groupValues[1].trim() }
        }
        val still = codeRanges(wiki)
        return markdownAny.replace(wiki) { m ->
            if ("://" in m.groupValues[2] || still.any { m.range.first in it } || escaped(wiki, m.range.first) || !meant(decode(m.groupValues[2]))) m.value
            else m.groupValues[1]
        }
    }

    private fun escaped(text: String, at: Int): Boolean {
        var i = at - 1
        while (i >= 0 && text[i] == '\\') i--
        return (at - 1 - i) % 2 == 1
    }

    private val alone = Regex("\\[\\[([^\\]|\\n]+)]]")
    private val wikiAny = Regex("!?\\[\\[([^\\]|\\n]+)(\\|[^\\]\\n]*)?]]")
    private val markdownAny = Regex("!?\\[([^\\[\\]\\n]*)]\\(([^()#\\n]+\\.md)(?:#[^()\\n]*)?\\)", RegexOption.IGNORE_CASE)

    /** The drawing or painting an ![[embed]] means: a full path wins, then the name nearest the top. */
    fun resolveEmbed(target: String, paths: Collection<String>): String? = paths.firstOrNull { it == target }
        ?: paths.firstOrNull { it.equals(target, ignoreCase = true) }
        ?: paths.filter { it.substringAfterLast('/').equals(target.substringAfterLast('/'), ignoreCase = true) }
            .minWithOrNull(compareBy({ it.count { c -> c == '/' } }, { it }))

    /** A [Markdown](link.md)'s target as a name: spaces and brackets arrive as %20 and the like. */
    internal fun decode(target: String): String =
        if ('%' !in target) target else runCatching { java.net.URLDecoder.decode(target.replace("+", "%2B"), "UTF-8") }.getOrDefault(target)

    /** Where the fenced code blocks and `inline code` are. */
    internal fun codeRanges(text: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var pos = 0
        var fence: String? = null
        var fenceStart = 0
        text.split('\n').forEach { line ->
            val t = line.trimStart()
            if (fence == null && (t.startsWith("```") || t.startsWith("~~~"))) {
                fence = t.take(3); fenceStart = pos
            } else if (fence != null && t.startsWith(fence!!)) {
                ranges += fenceStart..(pos + line.length); fence = null
            } else if (fence == null) {
                var i = line.indexOf('`')
                while (i >= 0) {
                    val end = line.indexOf('`', i + 1)
                    if (end < 0) break
                    ranges += (pos + i)..(pos + end)
                    i = line.indexOf('`', end + 1)
                }
            }
            pos += line.length + 1
        }
        if (fence != null) ranges += fenceStart..text.length
        return ranges
    }
}

/**
 * Keeps links meaning the same notes when some of them move. [moves] is each old path and its new one, and
 * [paths] is every note as it was before. Make one and use it on every note: working out names is the slow part.
 */
class LinkMoves(private val moves: Map<String, String>, paths: Collection<String>) {
    private val before = Links.Resolver(paths)
    private val after = Links.Resolver(paths.map { moves[it] ?: it })

    fun apply(text: String): String {
        if (moves.isEmpty() || ("[[" !in text && "](" !in text)) return text
        val code = Links.codeRanges(text)
        val wiki = wikiLink.replace(text) { m ->
            if (code.any { m.range.first in it }) return@replace m.value
            val new = renamed(m.groupValues[1]) ?: return@replace m.value
            "[[$new${heading(m.groupValues[1])}${m.groupValues[2]}]]"
        }
        val moved = Links.codeRanges(wiki)
        return markdownLink.replace(wiki) { m ->
            val target = m.groupValues[1]
            if ("://" in target || moved.any { m.range.first in it }) return@replace m.value
            val new = renamed(Links.decode(target)) ?: return@replace m.value
            val escaped = new.replace("%", "%25").replace("(", "%28").replace(")", "%29").let { if (' ' in target) it else it.replace(" ", "%20") }
            "]($escaped.md${m.groupValues[2]})"
        }
    }

    /** What a link should say now, or null to leave it exactly as it is. */
    private fun renamed(target: String): String? {
        val meant = before.resolve(target) ?: return null
        val now = moves[meant] ?: meant
        // A note that hasn't moved only needs a new link if something else has taken its name.
        if (meant !in moves && after.resolve(target) == meant) return null
        val full = now.removeSuffix(".md")
        val bare = full.substringAfterLast('/')
        // Keep the style it was written in: a bare name stays a bare name if that still works.
        return if ("/" !in Links.clean(target) && after.resolve(bare) == now) bare else full
    }

    private fun heading(target: String) = target.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }

    private companion object {
        val wikiLink = Regex("\\[\\[([^\\]|\\n]+)(\\|[^\\]\\n]*)?]]")
        val markdownLink = Regex("]\\(([^()#\\n]+\\.md)(#[^()\\n]*)?\\)", RegexOption.IGNORE_CASE)
    }
}

/** The same for ![[embeds]] of drawings and paintings, which go by file name. */
class EmbedMoves(private val moves: Map<String, String>, private val before: Collection<String>) {
    private val after = before.map { moves[it] ?: it }

    fun apply(text: String): String {
        if (moves.isEmpty() || "![[" !in text) return text
        val code = Links.codeRanges(text)
        return embed.replace(text) { m ->
            if (code.any { m.range.first in it }) return@replace m.value
            val target = m.groupValues[1].trim()
            val meant = Links.resolveEmbed(target, before) ?: return@replace m.value
            val now = moves[meant] ?: meant
            if (meant !in moves && Links.resolveEmbed(target, after) == meant) return@replace m.value
            val bare = now.substringAfterLast('/')
            "![[${if ("/" !in target && Links.resolveEmbed(bare, after) == now) bare else now}${m.groupValues[2]}]]"
        }
    }

    private companion object { val embed = Regex("!\\[\\[([^\\]|\\n]+\\.(?:svg|ora))(\\|[^\\]\\n]*)?]]", RegexOption.IGNORE_CASE) }
}

/** The notes and how they join up. A node with no [path] is a note that's linked to but not written yet. */
data class GraphNode(val id: String, val title: String, val path: String?, val links: Int)
data class Graph(val nodes: List<GraphNode>, val edges: List<Pair<Int, Int>>) {
    companion object {
        /** [notes] maps each note's path to the targets it links to. */
        fun of(notes: Map<String, List<String>>, showUnwritten: Boolean = true): Graph {
            val paths = notes.keys
            val resolver = Links.Resolver(paths)
            val pairs = linkedSetOf<Pair<String, String>>()
            val unwritten = linkedMapOf<String, String>()
            notes.forEach { (from, targets) ->
                targets.forEach { target ->
                    val to = resolver.resolve(target)
                    when {
                        to == from -> Unit
                        to != null -> pairs += ordered(from, to)
                        showUnwritten -> {
                            val name = target.substringBefore('#').trim().removeSuffix(".md")
                            if (name.isNotEmpty()) {
                                val id = "unwritten:${name.lowercase()}"
                                unwritten.putIfAbsent(id, name)
                                pairs += ordered(from, id)
                            }
                        }
                    }
                }
            }
            val count = HashMap<String, Int>()
            pairs.forEach { (a, b) ->
                count[a] = (count[a] ?: 0) + 1
                count[b] = (count[b] ?: 0) + 1
            }
            val nodes = paths.sorted().map { GraphNode(it, it.substringAfterLast('/').removeSuffix(".md"), it, count[it] ?: 0) } +
                unwritten.map { (id, name) -> GraphNode(id, name.substringAfterLast('/'), null, count[id] ?: 0) }
            val index = nodes.withIndex().associate { (i, n) -> n.id to i }
            return Graph(nodes, pairs.map { (a, b) -> index.getValue(a) to index.getValue(b) })
        }

        private fun ordered(a: String, b: String) = if (a < b) a to b else b to a
    }

    /** Just [path] and whatever's within [depth] links of it. */
    fun around(path: String, depth: Int = 1): Graph {
        val start = nodes.indexOfFirst { it.path == path }
        if (start < 0) return Graph(emptyList(), emptyList())
        val keep = linkedSetOf(start)
        repeat(depth) {
            val found = edges.filter { (a, b) -> a in keep || b in keep }.flatMap { (a, b) -> listOf(a, b) }
            keep += found
        }
        val order = keep.toList()
        val map = order.withIndex().associate { (new, old) -> old to new }
        return Graph(order.map { nodes[it] }, edges.filter { (a, b) -> a in keep && b in keep }.map { (a, b) -> map.getValue(a) to map.getValue(b) })
    }
}

/** A simple force-directed layout: nodes push apart, links pull together, and the middle draws everything in. */
class GraphLayout(private val graph: Graph, seed: Int = 7, from: GraphLayout? = null) {
    /** Cools with every step, so the layout always comes to rest. */
    private var heat = 1f
    val x = FloatArray(graph.nodes.size)
    val y = FloatArray(graph.nodes.size)
    private val vx = FloatArray(graph.nodes.size)
    private val vy = FloatArray(graph.nodes.size)
    /** Busy notes pull less per link, so a hub doesn't shake itself apart. */
    private val pull = run {
        val degree = IntArray(graph.nodes.size)
        graph.edges.forEach { (a, b) -> degree[a]++; degree[b]++ }
        FloatArray(graph.edges.size) { val (a, b) = graph.edges[it]; LINK_PULL / minOf(degree[a], degree[b]).coerceAtLeast(1) }
    }

    init {
        // A spiral start spreads nodes evenly and comes out the same every time.
        val golden = 2.39996f + seed * 0f
        for (i in x.indices) {
            val r = 30f * kotlin.math.sqrt(i + 1f)
            x[i] = r * kotlin.math.cos(golden * i)
            y[i] = r * kotlin.math.sin(golden * i)
        }
        // Keeps a note where it was when the graph changes, instead of the whole thing jumping.
        if (from != null) {
            val old = from.graph.nodes.withIndex().associate { (i, n) -> n.id to i }
            graph.nodes.forEachIndexed { i, n -> old[n.id]?.let { j -> x[i] = from.x[j]; y[i] = from.y[j] } }
            heat = .4f
        }
    }

    /** A node being dragged. Everything stands still until it's let go, so a note can be dropped on another without chasing it. */
    var held: Int = -1

    fun place(i: Int, px: Float, py: Float) {
        x[i] = px; y[i] = py; vx[i] = 0f; vy[i] = 0f
    }

    /** Gets things moving again after a drag. */
    fun reheat() { heat = maxOf(heat, .35f) }

    /** One step. Returns how much is still moving, so the caller knows when to stop. */
    fun step(): Float {
        val n = x.size
        if (n == 0) return 0f
        if (held in 0 until n) { vx.fill(0f); vy.fill(0f); return 0f }
        val fx = FloatArray(n)
        val fy = FloatArray(n)
        fun push(i: Int, j: Int) {
            var dx = x[i] - x[j]
            var dy = y[i] - y[j]
            var d2 = dx * dx + dy * dy
            if (d2 < 1f) { dx = 1f; dy = 0.5f; d2 = 1.25f }
            // Notes lying on top of each other ease apart: this would otherwise grow without limit as they touch.
            val f = REPEL / maxOf(d2, CLOSE * CLOSE)
            fx[i] += dx * f; fy[i] += dy * f
            fx[j] -= dx * f; fy[j] -= dy * f
        }
        if (n <= EVERY_PAIR_LIMIT) {
            for (i in 0 until n) for (j in i + 1 until n) push(i, j)
        } else {
            // A big vault only pushes against its neighbours, so a frame stays a frame.
            val cells = HashMap<Long, MutableList<Int>>(n)
            for (i in 0 until n) cells.getOrPut(cell(x[i], y[i])) { mutableListOf() } += i
            cells.forEach { (key, list) ->
                val cx = (key shr 32).toInt()
                val cy = key.toInt()
                for (a in cx - 1..cx + 1) for (b in cy - 1..cy + 1) {
                    val other = cells[(a.toLong() shl 32) or (b.toLong() and 0xFFFFFFFFL)] ?: continue
                    for (i in list) for (j in other) if (i < j) push(i, j)
                }
            }
        }
        graph.edges.forEachIndexed { e, (a, b) ->
            val dx = x[b] - x[a]
            val dy = y[b] - y[a]
            fx[a] += dx * pull[e]; fy[a] += dy * pull[e]
            fx[b] -= dx * pull[e]; fy[b] -= dy * pull[e]
        }
        var moving = 0f
        for (i in 0 until n) {
            fx[i] -= x[i] * .012f
            fy[i] -= y[i] * .012f
            vx[i] = (vx[i] + fx[i] * .35f) * .72f
            vy[i] = (vy[i] + fy[i] * .35f) * .72f
            val sx = (vx[i] * heat).coerceIn(-MAX_STEP, MAX_STEP)
            val sy = (vy[i] * heat).coerceIn(-MAX_STEP, MAX_STEP)
            x[i] += sx
            y[i] += sy
            moving += kotlin.math.abs(sx) + kotlin.math.abs(sy)
        }
        heat *= .99f
        return moving / n
    }

    private fun cell(px: Float, py: Float): Long {
        val cx = kotlin.math.floor(px / CELL).toInt()
        val cy = kotlin.math.floor(py / CELL).toInt()
        return (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
    }

    /** The zoom and offset (from the middle) that keep every node in a view this size, leaving [margin] around it. */
    fun fit(width: Float, height: Float, margin: Float): Triple<Float, Float, Float> {
        if (x.isEmpty()) return Triple(1f, 0f, 0f)
        val minX = x.min(); val maxX = x.max(); val minY = y.min(); val maxY = y.max()
        val zoom = minOf((width - margin * 2f) / (maxX - minX).coerceAtLeast(1f), (height - margin * 2f) / (maxY - minY).coerceAtLeast(1f)).coerceIn(.01f, 1.5f)
        return Triple(zoom, -(minX + maxX) / 2f * zoom, -(minY + maxY) / 2f * zoom)
    }

    fun nearest(px: Float, py: Float, within: Float): Int? {
        var best = -1
        var bestD = within * within
        for (i in x.indices) {
            val d = (x[i] - px) * (x[i] - px) + (y[i] - py) * (y[i] - py)
            if (d <= bestD) { best = i; bestD = d }
        }
        return best.takeIf { it >= 0 }
    }

    private companion object {
        const val EVERY_PAIR_LIMIT = 800
        const val REPEL = 5000f
        const val LINK_PULL = .08f
        /** Closer than this, the push between two notes stops growing. */
        const val CLOSE = 30f
        /** The most a note moves in one step, so nothing is ever flung across the graph. */
        const val MAX_STEP = 8f
        const val CELL = 320f
    }
}
