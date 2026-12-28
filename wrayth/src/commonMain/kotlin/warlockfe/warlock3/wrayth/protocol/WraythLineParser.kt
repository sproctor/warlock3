package warlockfe.warlock3.wrayth.protocol

import warlockfe.warlock3.wrayth.util.unescapeXml

internal interface MarkupListener {
    fun startTag(element: StartElement)

    fun endTag(name: String)

    fun text(text: String)
}

data class StartElement(
    val name: String,
    val attributes: Map<String, String>,
)

/**
 * Reads one line of the game's markup, telling [listener] about the tags and text in the order they
 * appear. The game only sends something like XML, so there are just three rules:
 *
 * - `<name attribute="value">`, `<name/>` and `</name>` are tags. An attribute with no value has its
 *   own name as its value.
 * - `<!-- comments -->` are skipped.
 * - Everything else is text, including a tag that is malformed. No text is ever dropped.
 *
 * Whether the tags are ones we know, or pair up, is for the listener to worry about.
 */
internal class WraythLineParser(
    private val line: String,
    private val listener: MarkupListener,
) {
    private var pos = 0
    private var textStart = 0 // Everything from here to the tag being read is text not yet reported.

    fun parse() {
        var tagStart = line.indexOf('<')
        while (tagStart >= 0) {
            pos = tagStart + 1
            if (!readComment(tagStart) && !readTag(tagStart)) pos = tagStart + 1 // It was only a '<'.
            tagStart = line.indexOf('<', pos)
        }
        reportText(line.length)
    }

    private fun readComment(tagStart: Int): Boolean {
        if (!line.startsWith("<!--", tagStart)) return false
        val close = line.indexOf("-->", tagStart + 4)
        if (close < 0) return false
        reportText(tagStart)
        pos = close + 3
        textStart = pos
        return true
    }

    private fun readTag(tagStart: Int): Boolean {
        val isEnd = accept('/')
        val name = readName() ?: return false
        val attributes = readAttributes() ?: return false
        val isEmpty = accept('/')
        if (!accept('>')) return false
        reportText(tagStart)
        textStart = pos
        if (!isEnd) listener.startTag(StartElement(name, attributes))
        if (isEnd || isEmpty) listener.endTag(name)
        return true
    }

    /** Null when an attribute is malformed. */
    private fun readAttributes(): Map<String, String>? {
        var attributes: HashMap<String, String>? = null
        while (true) {
            skipSpaces()
            val name = readName() ?: return attributes ?: emptyMap()
            skipSpaces()
            val value = if (accept('=')) readValue() ?: return null else name
            if (attributes == null) attributes = HashMap()
            attributes[name] = value
        }
    }

    /**
     * The game does not escape quotes inside a value, as in `noun=" - ["Kertigen's Honor"]"`. So a value
     * runs to the last quote before the next attribute's `=` or the end of the tag, not to the first.
     */
    private fun readValue(): String? {
        skipSpaces()
        val quote = line.getOrNull(pos)
        if (quote != '"' && quote != '\'') return null
        val start = pos + 1
        var end = line.indexOf(quote, start)
        if (end < 0) return null
        var i = end + 1
        while (i < line.length && line[i] != '=' && line[i] != '>') {
            if (line[i] == quote) end = i
            i++
        }
        pos = end + 1
        return unescapeXml(line.substring(start, end))
    }

    private fun readName(): String? {
        val start = pos
        while (pos < line.length && isNameChar(line[pos])) pos++
        return if (pos > start && line[start] !in '0'..'9') line.substring(start, pos) else null
    }

    private fun accept(char: Char): Boolean {
        val found = pos < line.length && line[pos] == char
        if (found) pos++
        return found
    }

    private fun skipSpaces() {
        while (pos < line.length && (line[pos] == ' ' || line[pos] == '\t')) pos++
    }

    private fun reportText(end: Int) {
        if (end > textStart) listener.text(unescapeXml(line.substring(textStart, end)))
    }

    private fun isNameChar(char: Char) = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_'
}
