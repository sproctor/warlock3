package warlockfe.warlock3.core.macro

/**
 * Splits a macro into what it does, in order:
 *
 * - `\x` is an entity. A backslash with no character after it is text.
 * - `@` is where the cursor ends up.
 * - `%name%` is a variable. The closing `%` is optional, and `%%` is a percent sign. Anything between
 *   the first `%` and the name is dropped.
 * - `{command}` is a command, which runs to the end of the macro when there is no `}`.
 * - Everything else is text.
 */
fun parseMacro(macro: String): List<MacroToken> {
    val tokens = mutableListOf<MacroToken>()
    val text = StringBuilder()
    var pos = 0

    fun add(token: MacroToken) {
        if (text.isNotEmpty()) tokens += MacroToken.Text(text.toString())
        text.clear()
        tokens += token
    }

    while (pos < macro.length) {
        val char = macro[pos++]
        when {
            char == '\\' && pos < macro.length && !macro[pos].isSurrogate() -> {
                add(MacroToken.Entity(macro[pos++]))
            }

            char == '@' -> {
                add(MacroToken.At)
            }

            char == '%' -> {
                while (pos < macro.length && macro[pos] != '%' && !isNameChar(macro[pos])) pos++
                val start = pos
                while (pos < macro.length && isNameChar(macro[pos])) pos++
                val closed = pos < macro.length && macro[pos] == '%'
                if (pos > start) {
                    add(MacroToken.Variable(macro.substring(start, pos)))
                } else if (closed) {
                    text.append('%')
                }
                if (closed) pos++
            }

            char == '{' -> {
                val end = macro.indexOf('}', pos).let { if (it < 0) macro.length else it }
                if (end > pos) add(MacroToken.Command(macro.substring(pos, end).lowercase()))
                pos = end + 1
            }

            else -> {
                text.append(char)
            }
        }
    }
    if (text.isNotEmpty()) tokens += MacroToken.Text(text.toString())
    return tokens
}

private fun isNameChar(char: Char) = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_' || char == '.'
