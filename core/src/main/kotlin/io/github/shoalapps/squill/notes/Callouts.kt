package io.github.shoalapps.squill.notes

/** What a callout is for, which decides its colour and picture. Obsidian's many names come down to these. */
enum class CalloutTone {
    NOTE, GOOD, WARNING, DANGER;

    companion object {
        fun of(kind: String): CalloutTone = when (kind) {
            "tip", "hint", "important", "success", "check", "done" -> GOOD
            "warning", "caution", "attention", "question", "help", "faq" -> WARNING
            "danger", "error", "bug", "failure", "fail", "missing" -> DANGER
            else -> NOTE
        }
    }
}
