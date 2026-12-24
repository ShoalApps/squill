package io.github.shoalapps.squill.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64

class WebPageTest {
    private fun body(markdown: String) = WebPage.export("T", markdown).substringAfter("<h1>T</h1>\n").substringBefore("</body>").replace("\n", "")

    @Test fun listsNestAndSwapKind() {
        assertEquals("<ul><li>a<ul><li>b</li><li>c</li></ul></li><li>d</li></ul>", body("- a\n  - b\n  - c\n- d"))
        assertEquals("<ol start=\"3\"><li>a</li><li>b</li></ol><ul><li>c</li></ul><p>end</p>", body("3. a\n4. b\n- c\n\nend"))
        assertEquals("<ul><li>a</li></ul><ul><li><input type=\"checkbox\" disabled checked> done</li></ul>".replace("</li></ul><ul><li>", "</li><li>"), body("- a\n- [x] done"))
        // An indent with nothing above it is still a list.
        assertEquals("<ul><li>deep</li></ul>", body("      - deep"))
    }

    @Test fun nothingInANoteCanRunInTheBrowser() {
        val page = WebPage.export("<b>&\"", "<script>alert(1)</script> [x](javascript:alert(1)) [y](https://a.b/?q=\"><script>)\n\n```\n</code><img>\n```")
        assertFalse(page.contains("<script"))
        assertFalse(page.contains("javascript:"))
        assertFalse(page.contains("<img"))
        assertTrue(page.contains("<title>&lt;b&gt;&amp;&quot;</title>"))
        assertTrue(page.contains("href=\"https://a.b/?q=&quot;&gt;&lt;script&gt;\""))
    }

    @Test fun drawingsAndPaintingsTravelInsideThePage() {
        val drawing = Sketch(strokes = listOf(Sketch.line(0f, 0f, 9f, 9f, 0, 2f)))
        val ora = ByteArrayOutputStream().also { writeZip(it, mapOf("mergedimage.png" to byteArrayOf(1, 2, 3))) }.toByteArray()
        val page = WebPage.export("T", "![[Boat.svg]]\n![[Sea.ora]]\n![[Gone.svg]]", { n -> drawing.takeIf { n == "Boat.svg" } }, { n -> ora.takeIf { n == "Sea.ora" } })
        assertTrue(page.contains("data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(drawing.toSvg().toByteArray())))
        assertTrue(page.contains("data:image/png;base64,AQID"))
        assertTrue(page.contains("[Missing drawing: Gone]"))
    }

    @Test fun theRestOfMarkdownComesThrough() {
        assertEquals("<h2><strong>H</strong></h2><p><em>i</em> <s>s</s> <code>c</code> <span class=\"note\">Alias</span> #tag</p><blockquote>q<br>r</blockquote><hr><table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td></td></tr></table>",
            body("## **H**\n*i* ~~s~~ `c` [[Boats|Alias]] #tag\n> q\n> r\n\n---\n\n| A | B |\n|---|---|\n| 1 |"))
    }
}
