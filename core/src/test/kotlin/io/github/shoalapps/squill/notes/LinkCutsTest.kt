package io.github.shoalapps.squill.notes

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LinkCutsTest {
    @get:Rule val folder = TemporaryFolder()
    private val resolver = Links.Resolver(listOf("Beta.md", "Ideas/Boats.md"))
    private val beta = GraphNode("Beta.md", "Beta", "Beta.md", 1)
    private val boats = GraphNode("Ideas/Boats.md", "Boats", "Ideas/Boats.md", 1)

    @Test fun wordsInASentenceStayWhenTheirLinkGoes() {
        assertEquals("See the plan and Beta#Two.\n", Links.cut("See [[Beta|the plan]] and [[Beta#Two]].\n", beta, resolver))
        assertEquals("A [[Beta]] and boats", Links.cut("A [[Beta]] and [boats](Ideas/Boats.md)", boats, resolver))
        assertEquals("`[[Beta]]` and \\[[Beta]]", Links.cut("`[[Beta]]` and \\[[Beta]]", beta, resolver))
        val new = GraphNode("unwritten:someday", "Someday", null, 1)
        assertEquals("Someday, [[Beta]]", Links.cut("[[Someday]], [[Beta]]", new, resolver))
    }

    @Test fun linksMadeInTheGraphGoAltogether() {
        val body = Links.addLink(Links.addLink("Hello", "Beta"), "Boats")
        assertEquals("Hello\n\n[[Boats]]\n", Links.cut(body, beta, resolver))
        assertEquals("Hello\n\n[[Beta]]\n", Links.cut(body, boats, resolver))
        assertEquals("", Links.cut(Links.addLink("", "Beta"), beta, resolver))
        assertEquals("```\n\n[[Beta]]", Links.cut("```\n\n[[Beta]]", beta, resolver))
    }

    @Test fun aCutGoesBothWaysAndCanBeTakenBack() {
        val vault = Vault(folder.root)
        vault.create("", "Beta", "To [[Boats]] now")
        vault.create("Ideas", "Boats", "Back to [[Beta]] too")
        val cuts = vault.cutLinks(listOf(beta to boats))
        assertEquals(2, cuts.size)
        assertEquals("To Boats now", vault.read("Beta.md").body.trim())
        assertTrue(Links.scan(vault.read("Ideas/Boats.md").body).first.isEmpty())
        assertTrue(vault.mendLinks(cuts))
        assertEquals("To [[Boats]] now", vault.read("Beta.md").body.trim())
        val again = vault.cutLinks(listOf(beta to boats))
        vault.save("Beta.md", "Written since", false, null)
        assertFalse(vault.mendLinks(again))
        assertEquals("Written since", vault.read("Beta.md").body.trim())
        assertEquals("Back to [[Beta]] too", vault.read("Ideas/Boats.md").body.trim())
    }

    @Test fun thingsMoveAndComeBackFromTheTrash() {
        val vault = Vault(folder.root)
        vault.create("", "Beta", "x")
        val drawing = vault.createSketch("", "Boat")
        vault.createFolder("", "Ideas")
        assertEquals("Ideas/Beta.md", vault.moveItem("Beta.md", "Ideas"))
        assertEquals("Ideas/Boat.svg", vault.moveItem(drawing, "Ideas"))
        val binned = vault.trash("Ideas/Beta.md")
        vault.create("Ideas", "Beta", "y")
        val second = vault.trash("Ideas/Beta.md")
        assertNotEquals(binned, second)
        assertEquals("x", vault.restore(binned).body.trim())
    }

    @Test fun aCutterFindsWhatItCrosses() {
        val points = Tentacle.trace(0f, 0f, 200f, 0f, 0f, 10f)
        assertEquals(.5f, Tentacle.crossing(points, 100f, -50f, 100f, 50f)!!, .05f)
        assertNull(Tentacle.crossing(points, 100f, 20f, 100f, 50f))
        assertNull(Tentacle.crossing(points, 100f, 50f, 100f, 50f))
        val (away, at) = Tentacle.nearest(points, 50f, 30f)
        assertTrue(away in 15f..45f)
        assertEquals(.25f, at, .1f)
    }
}
