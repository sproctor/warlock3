package warlockfe.warlock3.scripting.wsl

// A label is anything without a space or colon, taken as it is: a "%" in one is only a character. The
// colon in `if("a:b" = %x) then` doesn't make one.
private val labelRegex = Regex("""(?!if\()([^\s:]+):""", RegexOption.IGNORE_CASE)

/** Parses a script into one [WslLine] per line of [script], so a line's index is its line number less one. */
internal fun parseWsl(script: String): List<WslLine> {
    val lines = mutableListOf<WslLine>()
    val ifs = mutableListOf<IfBuilder>()
    val openBlocks = mutableListOf<IfBuilder>()
    // The `if` that an `elseif` or `else` would belong to: one that the last line, other than blanks and comments, ended.
    var ended: IfBuilder? = null

    fun add(
        target: IfBuilder,
        branch: WslStatement.If.Branch,
    ) {
        target.branches += branch
        if (branch.command == null) {
            openBlocks += target
            ended = null
        } else {
            target.end = branch.line + 1
            ended = target
        }
    }

    /** The `if` that an `elseif` or `else` goes on with, given the one whose block its line closed, if any. */
    fun continued(closed: IfBuilder?): IfBuilder? = (closed ?: ended)?.takeIf { it.branches.last().condition != null }

    script.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, text ->
        val parser = WslLineParser(text, index)
        val labels = parser.labels()
        var statement: WslStatement = emptyCommand
        if (labels.isNotEmpty()) ended = null
        if (!parser.atEnd()) {
            val closed =
                if (parser.accept("}")) {
                    openBlocks.removeLastOrNull() ?: parser.fail("\"}\" without a \"{\" before it")
                } else {
                    null
                }
            closed?.closingLines?.add(index)
            when {
                parser.accept("elseif") -> {
                    val target = continued(closed) ?: parser.fail("\"elseif\" without an \"if\" before it")
                    add(target, parser.ifBranch())
                }

                parser.accept("else") -> {
                    val target = continued(closed) ?: parser.fail("\"else\" without an \"if\" before it")
                    add(target, parser.elseBranch())
                }

                closed != null -> {
                    if (!parser.atEnd()) parser.fail("expected \"elseif\", \"else\" or nothing after \"}\"")
                    closed.end = index + 1
                    ended = closed
                }

                parser.accept("if") -> {
                    add(IfBuilder(index).also { ifs += it }, parser.ifBranch())
                }

                else -> {
                    statement = parser.command()
                    ended = null
                }
            }
        }
        lines += WslLine(index + 1, labels, statement)
    }
    openBlocks.lastOrNull()?.let { syntaxError(it.branches.last().line, "\"{\" without a \"}\" after it") }
    for (builder in ifs) {
        lines[builder.line] = lines[builder.line].copy(statement = WslStatement.If(builder.branches, builder.end))
        for (line in builder.closingLines) {
            lines[line] = lines[line].copy(statement = WslStatement.Jump(builder.end))
        }
    }
    return lines
}

private val emptyCommand = WslStatement.WslCommand(emptyList())

/** An `if` whose end hasn't been reached. Lines are indexes, as in [WslStatement.If]. */
private class IfBuilder(
    val line: Int,
) {
    val branches = mutableListOf<WslStatement.If.Branch>()
    val closingLines = mutableListOf<Int>()
    var end = line + 1
}

private fun syntaxError(
    lineIndex: Int,
    message: String,
): Nothing = throw WslParseException("Syntax error: line ${lineIndex + 1}: $message")

private class WslLineParser(
    private val line: String,
    private val lineIndex: Int,
) {
    private var pos = 0

    fun labels(): List<String> {
        val labels = mutableListOf<String>()
        while (!atEnd()) {
            val label = labelRegex.matchAt(line, pos) ?: break
            labels += label.groupValues[1]
            pos = label.range.last + 1
        }
        return labels
    }

    /** What follows an `if` or `elseif`. */
    fun ifBranch(): WslStatement.If.Branch {
        val condition = expression()
        if (accept("{")) return block(condition)
        if (!accept("then")) fail("expected \"then\" or \"{\"")
        // Without braces, it wouldn't be clear which of the two an `else` belongs to.
        if (isNext("if")) fail("an \"if\" can't follow \"then\", put it in \"{ }\"")
        if (isNext("{")) fail("\"{\" can't follow \"then\", use it in place of \"then\"")
        // The command is the rest of the line, even if there is an "else" in it.
        return WslStatement.If.Branch(lineIndex, condition, command())
    }

    /** What follows an `else`. */
    fun elseBranch(): WslStatement.If.Branch {
        if (accept("{")) return block(condition = null)
        if (isNext("if")) fail("\"else if\" has to be written \"elseif\"")
        return WslStatement.If.Branch(lineIndex, condition = null, command())
    }

    private fun block(condition: WslExpression?): WslStatement.If.Branch {
        if (!atEnd()) fail("expected nothing after \"{\"")
        return WslStatement.If.Branch(lineIndex, condition, command = null)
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

    private fun name(): String? {
        val name = line.substring(pos).takeWhile(::isNameChar)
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

    /** Whether only a comment, if anything, is left. */
    fun atEnd(): Boolean {
        skipBlanks()
        return pos == line.length || line[pos] == '#' || line[pos] == ';'
    }

    /** Whether [token] is next, blanks aside. A word has to be the whole of the next word. */
    private fun isNext(token: String): Boolean {
        skipBlanks()
        val end = pos + token.length
        return line.startsWith(token, pos, ignoreCase = true) &&
            !(isNameChar(token.last()) && end < line.length && isNameChar(line[end]))
    }

    /** Moves past [token] if it is next. */
    fun accept(token: String): Boolean {
        val found = isNext(token)
        if (found) pos += token.length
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
        syntaxError(lineIndex, "$message at: $found")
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
