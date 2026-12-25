package io.github.shoalapps.squill.notes

import java.util.Base64

/** A note as one web page that stands on its own: pictures are inside it, and it fetches and runs nothing. */
object WebPage {
    fun export(title: String, markdown: String, sketch: (String) -> Sketch? = { null }, painting: (String) -> ByteArray? = { null }): String {
        val out = StringBuilder()
        // One entry for each list that's open, innermost last, holding its closing tag.
        val lists = ArrayDeque<String>()
        fun closeTo(depth: Int) { while (lists.size > depth) out.append("</li>").append(lists.removeLast()).append('\n') }
        fun item(indent: Int, tag: String, start: Int?, inner: String) {
            val depth = minOf(indent, lists.size) + 1
            closeTo(depth)
            if (lists.size == depth && lists.last() != "</$tag>") closeTo(depth - 1)
            if (lists.size < depth) {
                out.append(if (start != null && start != 1) "<$tag start=\"$start\">" else "<$tag>")
                lists += "</$tag>"
            } else out.append("</li>")
            out.append("<li>").append(inner)
        }
        Markdown.parse(markdown).forEach { b ->
            when (b) {
                is Block.Bullet -> { item(b.indent, "ul", null, inline(b.text)); return@forEach }
                is Block.Numbered -> { item(b.indent, "ol", b.number, inline(b.text)); return@forEach }
                is Block.Task -> { item(b.indent, "ul", null, "<input type=\"checkbox\" disabled${if (b.done) " checked" else ""}> " + inline(b.text)); return@forEach }
                else -> closeTo(0)
            }
            when (b) {
                is Block.Heading -> out.append("<h${b.level}>").append(inline(b.text)).append("</h${b.level}>")
                is Block.Paragraph -> out.append("<p>").append(inline(b.text).replace("\n", "<br>\n")).append("</p>")
                is Block.Quote -> out.append("<blockquote>").append(if (b.kind == null) "" else "<strong>${inline(b.title)}</strong><br>").append(b.body.split('\n').joinToString("<br>") { inline(it) }).append("</blockquote>")
                is Block.Code -> out.append("<pre><code>").append(html(b.text)).append("</code></pre>")
                is Block.Rule -> out.append("<hr>")
                is Block.Table -> {
                    val cols = (listOf(b.header) + b.rows).maxOf { it.size }
                    fun row(cells: List<String>, tag: String) = "<tr>" + (0 until cols).joinToString("") { "<$tag>${inline(cells.getOrElse(it) { "" })}</$tag>" } + "</tr>"
                    out.append("<table>").append(row(b.header, "th")).append(b.rows.joinToString("") { row(it, "td") }).append("</table>")
                }
                is Block.Embed -> out.append(picture(b.target, sketch, painting))
                is Block.Bullet, is Block.Numbered, is Block.Task -> Unit
            }
            out.append('\n')
        }
        closeTo(0)
        return "<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n<title>${html(title)}</title>\n<style>$STYLE</style>\n</head>\n<body>\n<h1>${html(title)}</h1>\n$out</body>\n</html>\n"
    }

    private fun picture(target: String, sketch: (String) -> Sketch?, painting: (String) -> ByteArray?): String {
        val name = html(target.substringAfterLast('/').substringBeforeLast('.'))
        val data = sketch(target)?.let { "image/svg+xml" to it.toSvg().toByteArray() }
            ?: painting(target)?.let { ora -> runCatching { readZip(ora.inputStream())["mergedimage.png"] }.getOrNull() }?.let { "image/png" to it }
            ?: return "<p><em>[Missing drawing: $name]</em></p>"
        return "<p><img alt=\"$name\" src=\"data:${data.first};base64,${Base64.getEncoder().encodeToString(data.second)}\"></p>"
    }

    private fun inline(text: String): String = Markdown.inlines(text).joinToString("") { i ->
        var s = html(i.text)
        if (i.code) s = "<code>$s</code>"
        if (i.bold) s = "<strong>$s</strong>"
        if (i.italic) s = "<em>$s</em>"
        if (i.strike) s = "<s>$s</s>"
        if (i.highlight) s = "<mark>$s</mark>"
        val url = i.url
        when {
            // Only ordinary addresses: anything else could run as a script in someone's browser.
            url != null && safe.any { url.startsWith(it, ignoreCase = true) } -> "<a href=\"${html(url)}\">$s</a>"
            // The other notes don't travel with this page, so there's nowhere for a link to go.
            i.note != null -> "<span class=\"note\">$s</span>"
            else -> s
        }
    }

    private val safe = listOf("https://", "http://", "mailto:")
    private fun html(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private const val STYLE = "body{max-width:44rem;margin:2rem auto;padding:0 1rem;font:17px/1.6 system-ui,sans-serif;color:#1b1b21;background:#fff}" +
        "a,.note{color:#4a4fa3}img{max-width:100%}table{border-collapse:collapse}th,td{border:1px solid #bbb;padding:.4rem .7rem;text-align:left}" +
        "pre{background:#f2f1f7;padding:.8rem;border-radius:8px;overflow:auto}blockquote{margin-left:0;padding-left:1rem;border-left:4px solid #4a4fa3;font-style:italic}" +
        "@media(prefers-color-scheme:dark){body{color:#e4e1e9;background:#131318}a,.note,blockquote{color:#bec2ff}pre{background:#2a2a31}}"
}
