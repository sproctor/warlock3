package warlockfe.warlock3.scripting.wsl

// A label alone on its line, as Wrayth has them, can be anything without a space or colon. One with a
// statement after it is ours, and is held to letters, digits, "_" and "." so as not to claim that text.
private val labelRegex = Regex("""([^\s:]+(?=:\s*$)|[A-Za-z0-9_.]+):""")

/** Parses a script into one [WslLine] per line of [script], so a line's index is its line number less one. */
internal fun parseWsl(script: String): List<WslLine> {
    val lines = mutableListOf<WslLine>()
    // Where the `if` is that an `else` would belong to: the last line that wasn't blank or a comment.
    var ifIndex: Int? = null
    script.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, text ->
        val parser = WslLineParser(text, index + 1)
        val elseCommand = parser.elseCommand()
        val line = parser.line()
        if (elseCommand != null) {
            val target = ifIndex ?: parser.fail("\"else\" without an \"if\" before it")
            val conditional = lines[target].statement as WslStatement.ConditionalStatement
            lines[target] = lines[target].copy(statement = conditional.copy(elseCommand = elseCommand))
            ifIndex = null
        } else if (line.statement is WslStatement.ConditionalStatement) {
            ifIndex = index
        } else if (line.labels.isNotEmpty() || line.statement != emptyCommand) {
            ifIndex = null
        }
        lines += line
    }
    return lines
}

private val emptyCommand = WslStatement.WslCommand(emptyList())

private class WslLineParser(
    private val line: String,
    private val lineNumber: Int,
) {
    private var pos = 0

    fun line(): WslLine {
        val labels = mutableListOf<String>()
        while (!atComment()) {
            val label = labelRegex.matchAt(line, pos) ?: break
            labels += label.groupValues[1]
            pos = label.range.last + 1
        }
        return WslLine(lineNumber, labels, statement())
    }

    /** The command of an `else` line, leaving nothing for [line], or null when this isn't one. */
    fun elseCommand(): WslStatement.WslCommand? {
        skipBlanks()
        val labelled = labelRegex.matchAt(line, pos) != null
        return if (!labelled && accept("else")) command() else null
    }

    private fun statement(): WslStatement =
        when {
            atComment() -> {
                emptyCommand
            }

            accept("if") -> {
                val condition = expression()
                expect("then")
                // The command is the rest of the line, even if there is an "else" in it.
                WslStatement.ConditionalStatement(condition, command(), elseCommand = null)
            }

            else -> {
                command()
            }
        }

    fun command(): WslStatement.WslCommand {
        skipBlanks()
        return WslStatement.WslCommand(contents(end = null))
    }

    /** Text with its variables and expressions picked out, up to the character [end] or the end of the line. */
    private fun contents(end: Char?): List<WslCommandContent> {
        val contents = mutableListOf<WslCommandContent>()
        val text = StringBuilder()

        fun add(content: WslCommandContent) {
            if (text.isNotEmpty()) contents += WslCommandContent.Text(text.toString())
            text.clear()
            contents += content
        }

        while (pos < line.length && line[pos] != end) {
            val start = pos
            val char = line[pos++]
            val next = line.getOrNull(pos)
            when {
                // Only a quote and a backslash can be escaped, so "\d" in a regex is left alone.
                char == '\\' && end != null && (next == end || next == '\\') -> {
                    text.append(line[pos])
                    pos++
                }

                char != '%' -> {
                    text.append(char)
                }

                next == '%' -> {
                    text.append('%')
                    pos++
                }

                next == '{' -> {
                    pos++
                    add(WslCommandContent.Expression(expression()))
                    expect("}")
                }

                else -> {
                    val name = variableName()
                    if (name != null) {
                        add(WslCommandContent.Variable(name, source = line.substring(start, pos)))
                    } else {
                        text.append('%')
                    }
                }
            }
        }
        if (text.isNotEmpty()) contents += WslCommandContent.Text(text.toString())
        return contents
    }

    /** The name after a `%`, or null when there is none. The closing `%` is optional. */
    private fun variableName(): String? {
        val name = name() ?: return null
        if (line.getOrNull(pos) == '%') pos++
        return name
    }

    // A "." can be in a name but not end it: "get %item." is a sentence.
    private fun name(): String? {
        val name = line.substring(pos).takeWhile(::isNameChar).trimEnd('.')
        pos += name.length
        return name.ifEmpty { null }
    }

    /** An expression of operators that bind at least as tightly as [minPrecedence]. */
    private fun expression(minPrecedence: Int = 0): WslExpression {
        var left = operand()
        while (true) {
            val operator =
                WslBinaryOperator.entries.firstOrNull { operator ->
                    operator.precedence >= minPrecedence && operator.symbols.any { accept(it) }
                } ?: return left
            left = WslExpression.Binary(operator, left, expression(operator.precedence + 1))
        }
    }

    private fun operand(): WslExpression {
        WslPrefixUnaryOperator.entries.firstOrNull { operator -> operator.symbols.any { accept(it) } }?.let {
            return WslExpression.Unary(it, operand())
        }
        var value = value()
        while (accept("[")) {
            value = WslExpression.Index(value, expression())
            expect("]")
        }
        return value
    }

    private fun value(): WslExpression {
        skipBlanks()
        val next = line.getOrNull(pos)
        return when {
            accept("(") -> {
                expression().also { expect(")") }
            }

            accept("\"") -> {
                val contents = contents(end = '"')
                expect("\"")
                WslExpression.Text(contents)
            }

            accept("%") -> {
                WslExpression.Variable(variableName() ?: fail("expected a variable name after \"%\""))
            }

            accept("true") -> {
                WslExpression.Literal(WslBoolean(true))
            }

            accept("false") -> {
                WslExpression.Literal(WslBoolean(false))
            }

            next != null && (next.isAsciiDigit() || next == '.') -> {
                val number = line.substring(pos).takeWhile { it.isAsciiDigit() || it == '.' }
                pos += number.length
                WslExpression.Literal(WslNumber(number.toDoubleOrNull() ?: fail("\"$number\" is not a number")))
            }

            else -> {
                val start = pos
                val name = name()
                if (name == null || name.lowercase() in reservedWords) {
                    pos = start
                    fail("expected a value")
                }
                WslExpression.Variable(name)
            }
        }
    }

    private fun atComment(): Boolean {
        skipBlanks()
        return line.startsWith('#', pos) || line.startsWith(';', pos)
    }

    private fun String.startsWith(
        char: Char,
        index: Int,
    ): Boolean = getOrNull(index) == char

    /** Moves past [token] if it is next, blanks aside. A word has to be the whole of the next word. */
    private fun accept(token: String): Boolean {
        skipBlanks()
        val end = pos + token.length
        val found =
            line.startsWith(token, pos, ignoreCase = true) &&
                !(isNameChar(token.last()) && end < line.length && isNameChar(line[end]))
        if (found) pos = end
        return found
    }

    private fun expect(token: String) {
        if (!accept(token)) fail("expected \"$token\"")
    }

    private fun skipBlanks() {
        while (pos < line.length && line[pos].isWhitespace()) pos++
    }

    fun fail(message: String): Nothing {
        val found = line.substring(pos).trim().ifEmpty { "the end of the line" }
        throw WslParseException("Syntax error: line $lineNumber: $message at: $found")
    }
}

private val reservedWords =
    buildSet {
        WslBinaryOperator.entries.forEach { addAll(it.symbols) }
        WslPrefixUnaryOperator.entries.forEach { addAll(it.symbols) }
        add("then")
    }

private fun Char.isAsciiDigit() = this in '0'..'9'

private fun isNameChar(char: Char) = char in 'a'..'z' || char in 'A'..'Z' || char.isAsciiDigit() || char == '_' || char == '.'
