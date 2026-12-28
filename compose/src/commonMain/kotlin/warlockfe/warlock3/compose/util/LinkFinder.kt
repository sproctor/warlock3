package warlockfe.warlock3.compose.util

// The start of a web address: `http://`, `https://` or `www.`, with something to look up after it.
private val linkStart = Regex("""\b(?:https?://|www\.)(?=[a-z0-9])""", RegexOption.IGNORE_CASE)

/** Finds the web addresses in [text], in order. */
fun findLinks(text: String): List<IntRange> {
    var match = linkStart.find(text) ?: return emptyList()
    val links = mutableListOf<IntRange>()
    while (true) {
        val end = findLinkEnd(text, from = match.range.last + 1)
        links += match.range.first until end
        match = linkStart.find(text, end) ?: return links
    }
}

/**
 * An address runs to the next space, quote, angle bracket or closing bracket it did not open itself.
 * Punctuation belongs to it only when more of the address follows, since otherwise it is the sentence's.
 */
private fun findLinkEnd(
    text: String,
    from: Int,
): Int {
    var end = from
    var openBrackets = 0
    for (i in from until text.length) {
        when (val char = text[i]) {
            '"', '<', '>', '`' -> return end
            '.', ',', ':', ';', '!', '?', '\'' -> Unit
            '(', '[', '{' -> openBrackets++
            ')', ']', '}' -> if (--openBrackets < 0) return end else end = i + 1
            else -> if (char.isWhitespace()) return end else end = i + 1
        }
    }
    return end
}
