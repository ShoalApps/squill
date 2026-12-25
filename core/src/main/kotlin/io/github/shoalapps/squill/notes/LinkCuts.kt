package io.github.shoalapps.squill.notes

/** A note that had links taken out of it, as it was and as it is, so they can be put back. */
data class LinkCut(val path: String, val before: String, val after: String)

/** Takes out every link between each of these pairs of notes, whichever way round it was written. */
fun Vault.cutLinks(pairs: List<Pair<GraphNode, GraphNode>>): List<LinkCut> {
    val resolver = Links.Resolver(stats().map { it.path }.filter { it.endsWith(".md", ignoreCase = true) })
    val before = LinkedHashMap<String, String>()
    pairs.flatMap { (a, b) -> listOf(a to b, b to a) }.forEach { (from, to) ->
        val path = from.path?.takeIf(::exists) ?: return@forEach
        val note = read(path)
        val updated = Links.cut(note.body, to, resolver)
        if (updated == note.body) return@forEach
        before.putIfAbsent(path, note.body)
        save(path, updated, note.pinned, note.colour)
    }
    return before.map { (path, body) -> LinkCut(path, body, read(path).body) }
}

/** Puts back what [cutLinks] took out. A note that has been written in since is left alone, and that makes this false. */
fun Vault.mendLinks(cuts: List<LinkCut>): Boolean = cuts.map { cut ->
    val note = if (exists(cut.path)) read(cut.path) else null
    if (note?.body == cut.after) { save(cut.path, cut.before, note.pinned, note.colour); true } else false
}.all { it }

/** Moves anything in the vault to another folder, keeping its name and the links to it. Returns where it is now. */
fun Vault.moveItem(path: String, folder: String): String {
    val name = path.substringAfterLast('/').substringBeforeLast('.')
    return when (path.substringAfterLast('.').lowercase()) {
        "md" -> move(path, folder, name).path
        "deck" -> moveDeck(path, folder, name)
        else -> moveFile(path, folder, name)
    }
}
