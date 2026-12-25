package io.github.shoalapps.squill.notes

import kotlin.math.abs

/** Clear space kept round the edge of a slide by the layouts, and what things line up with. */
const val SLIDE_MARGIN = 80f

/** What a new slide starts with. */
enum class SlideLayout(val label: String) {
    CONTENT("Heading and text"), TITLE("Title"), COLUMNS("Two columns"), STATEMENT("Big statement"), HEADING("Heading only"), BLANK("Blank");

    /** A new slide in this layout, in the same colours as [like], so it matches the ones around it. */
    fun slide(id: Long, like: Slide? = null): Slide {
        fun text(n: Int, x: Float, y: Float, w: Float, h: Float, words: String, size: Float, bold: Boolean = false, align: String = "left") =
            Element(id * 10 + n, "text", x, y, w, h, words, size = size, bold = bold, align = align)
        val heading = text(1, 80f, 50f, 1120f, 110f, "A heading", 52f, bold = true)
        val plain = when (this) {
            CONTENT -> Deck.contentSlide(id)
            TITLE -> Deck.titleSlide(id)
            COLUMNS -> Slide(id, elements = listOf(heading, text(2, 80f, 180f, 540f, 460f, "On one side", 32f), text(3, 660f, 180f, 540f, 460f, "On the other", 32f)))
            STATEMENT -> Slide(id, elements = listOf(text(1, 120f, 240f, 1040f, 240f, "One thing to remember", 84f, bold = true, align = "center")))
            HEADING -> Slide(id, elements = listOf(heading))
            BLANK -> Slide(id)
        }
        // A white slide keeps the layouts' own colours.
        return if (like == null || like.background == plain.background) plain else SlideTheme.of(like.background).on(plain)
    }
}

/** Words a layout puts in for you to write over, which aren't worth keeping. */
private val placeholders: Set<String> = SlideLayout.entries.flatMap { l -> l.slide(1).elements.map { it.text } }.toSet()

val Element.isPlaceholder: Boolean get() = kind == "text" && (text.isBlank() || text in placeholders)

/** This slide arranged as [layout]. What was written moves into the new places in order, and everything else stays put. */
fun Slide.arranged(layout: SlideLayout, newId: () -> Long): Slide {
    val written = ArrayDeque(elements.filter { it.kind == "text" && !it.isPlaceholder })
    val places = layout.slide(1, like = this).elements.map { place ->
        val old = written.removeFirstOrNull()
        if (old == null) place.copy(id = newId()) else place.copy(id = old.id, text = old.text, step = old.step)
    }
    return copy(elements = elements.filter { it.kind != "text" } + places + written)
}

/** A set of colours that go together. [ink] is for headings and outlines, [soft] for the rest of the words. */
data class SlideTheme(val name: String, val background: Int, val ink: Int, val soft: Int, val fill: Int) {
    /** Recolours a slide. Where things are and what they say stays, and so do pictures. */
    fun on(slide: Slide): Slide = slide.copy(background = background, elements = slide.elements.map { e ->
        when (e.kind) {
            "image" -> e
            "line" -> e.copy(colour = ink)
            else -> e.copy(colour = if (e.kind != "text" || e.bold || e.size >= 44f) ink else soft, fill = if (e.fill < 0) -1 else fill)
        }
    })

    companion object {
        val all = listOf(
            SlideTheme("Plain", 0xFFFFFF, 0x1B1B1F, 0x3C3C43, 0xE1E0F9),
            SlideTheme("Paper", 0xFFFBF5, 0x5A3A1E, 0x4A4038, 0xF3E3CC),
            SlideTheme("Night", 0x15161C, 0xFFFFFF, 0xC9CBD6, 0x2E3150),
            SlideTheme("Ocean", 0x0B3C49, 0xF2FBFC, 0xBFE3E8, 0x14596B),
            SlideTheme("Forest", 0xEEF5EC, 0x1F4D2B, 0x33503A, 0xCFE5CB),
            SlideTheme("Berry", 0x4A1033, 0xFFF0F7, 0xF3C6DD, 0x6E1E4F),
        )

        /** The theme with this background, or readable words for a background that isn't in one. */
        fun of(background: Int): SlideTheme = all.firstOrNull { it.background == background } ?: (background and 0xFFFFFF).let { b ->
            val bright = .3f * (b shr 16) + .59f * ((b shr 8) and 255) + .11f * (b and 255) > 140f
            if (bright) SlideTheme("", b, 0x1B1B1F, 0x1B1B1F, 0xFFFFFF) else SlideTheme("", b, 0xFFFFFF, 0xFFFFFF, 0x1B1B1F)
        }
    }
}

fun Deck.themed(theme: SlideTheme): Deck = copy(slides = slides.map(theme::on))

/** Places to send something on a slide, inside its margins. */
enum class SlidePlace(val label: String) {
    LEFT("Left of slide"), CENTRE("Centre of slide"), RIGHT("Right of slide"), TOP("Top of slide"), MIDDLE("Middle of slide"), BOTTOM("Bottom of slide");

    fun put(e: Element): Element = when (this) {
        LEFT -> e.copy(x = SLIDE_MARGIN)
        CENTRE -> e.copy(x = (SLIDE_W - e.w) / 2f)
        RIGHT -> e.copy(x = SLIDE_W - SLIDE_MARGIN - e.w)
        TOP -> e.copy(y = SLIDE_MARGIN)
        MIDDLE -> e.copy(y = (SLIDE_H - e.h) / 2f)
        BOTTOM -> e.copy(y = SLIDE_H - SLIDE_MARGIN - e.h)
    }
}

/** Where something being dragged ends up, and the lines it has caught on, to be shown. */
data class SlideSnap(val x: Float, val y: Float, val upright: Float? = null, val level: Float? = null)

/** Lines up [e] with the slide's middle and margins and the other things on it, if it's within [reach] of doing so. */
fun Slide.snap(e: Element, reach: Float = 14f): SlideSnap {
    val others = elements.filter { it.id != e.id }
    // An edge or the middle of the thing, against each line worth catching on: how far to move, and the line.
    fun nearest(at: Float, size: Float, lines: List<Float>): Pair<Float, Float>? =
        lines.flatMap { line -> listOf(line - at, line - (at + size / 2f), line - (at + size)).map { it to line } }
            .minByOrNull { abs(it.first) }?.takeIf { abs(it.first) <= reach }
    val across = nearest(e.x, e.w, listOf(SLIDE_W / 2f, SLIDE_MARGIN, SLIDE_W - SLIDE_MARGIN) + others.flatMap { listOf(it.x, it.x + it.w / 2f, it.x + it.w) })
    val down = nearest(e.y, e.h, listOf(SLIDE_H / 2f, SLIDE_MARGIN, SLIDE_H - SLIDE_MARGIN) + others.flatMap { listOf(it.y, it.y + it.h / 2f, it.y + it.h) })
    return SlideSnap(e.x + (across?.first ?: 0f), e.y + (down?.first ?: 0f), across?.second, down?.second)
}
