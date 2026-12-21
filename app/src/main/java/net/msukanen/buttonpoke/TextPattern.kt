package net.msukanen.buttonpoke

/** grep -i for screen text: a case-insensitive regex that may match anywhere in a label. */
object TextPattern {
    /** Null if [pattern] is not a regex, or would match an empty label (and so nearly everything). */
    fun compile(pattern: String): Regex? =
        runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()?.takeUnless { it.containsMatchIn("") }
}
