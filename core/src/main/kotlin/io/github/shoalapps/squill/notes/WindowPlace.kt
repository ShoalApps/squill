package io.github.shoalapps.squill.notes

/** Where the computer app's window was left. */
data class WindowPlace(val x: Int, val y: Int, val width: Int, val height: Int, val maximised: Boolean = false) {
    fun write() = "$x $y $width $height" + if (maximised) " maximised" else ""

    /**
     * This place, made to fit the screens there are now, or null if none of them would show enough of
     * it to grab. A monitor may have been unplugged since. Each screen is an x, y, width and height.
     */
    fun on(screens: List<WindowPlace>): WindowPlace? {
        val screen = screens.maxByOrNull { overlap(it) } ?: return null
        val fitted = copy(width = width.coerceIn(400, maxOf(400, screen.width)), height = height.coerceIn(300, maxOf(300, screen.height)))
        // The title bar is what moves a window, so its top edge has to be reachable.
        val across = minOf(fitted.x + fitted.width, screen.x + screen.width) - maxOf(fitted.x, screen.x)
        return fitted.takeIf { across >= 120 && it.y >= screen.y - 8 && it.y <= screen.y + screen.height - 80 }
    }

    private fun overlap(o: WindowPlace): Long =
        (minOf(x + width, o.x + o.width) - maxOf(x, o.x)).coerceAtLeast(0).toLong() * (minOf(y + height, o.y + o.height) - maxOf(y, o.y)).coerceAtLeast(0)

    companion object {
        fun read(text: String): WindowPlace? {
            val parts = text.trim().split(' ')
            val n = parts.take(4).map { it.toIntOrNull() ?: return null }
            if (n.size < 4 || n[2] <= 0 || n[3] <= 0) return null
            return WindowPlace(n[0], n[1], n[2], n[3], parts.getOrNull(4) == "maximised")
        }
    }
}
