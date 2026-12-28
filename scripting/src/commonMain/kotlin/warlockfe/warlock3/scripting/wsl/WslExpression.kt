package warlockfe.warlock3.scripting.wsl

/** What follows an `if`, or is inside `%{ }`. */
sealed class WslExpression {
    abstract fun getValue(context: WslContext): WslValue

    data class Literal(
        val value: WslValue,
    ) : WslExpression() {
        override fun getValue(context: WslContext): WslValue = value
    }

    /** A quoted string, which can have variables in it. */
    data class Text(
        val contents: List<WslCommandContent>,
    ) : WslExpression() {
        override fun getValue(context: WslContext): WslValue = WslString(contents.getText(context))
    }

    data class Variable(
        val name: String,
    ) : WslExpression() {
        override fun getValue(context: WslContext): WslValue = context.lookupVariable(name) ?: WslNull
    }

    data class Index(
        val value: WslExpression,
        val key: WslExpression,
    ) : WslExpression() {
        override fun getValue(context: WslContext): WslValue = value.getValue(context).getProperty(key.getValue(context).toText())
    }

    data class Unary(
        val operator: WslPrefixUnaryOperator,
        val operand: WslExpression,
    ) : WslExpression() {
        override fun getValue(context: WslContext): WslValue = operator.getValue(operand.getValue(context))
    }

    data class Binary(
        val operator: WslBinaryOperator,
        val left: WslExpression,
        val right: WslExpression,
    ) : WslExpression() {
        override fun getValue(context: WslContext): WslValue = operator.getValue(left.getValue(context), right.getValue(context))
    }
}

/**
 * The operators between two values. Those with a higher [precedence] bind more tightly. The parser
 * tries them in order, so a symbol has to come before any other that it starts with.
 */
enum class WslBinaryOperator(
    val precedence: Int,
    vararg val symbols: String,
    private val operation: (WslValue, WslValue) -> WslValue,
) {
    OR(1, "or", "||", operation = { a, b -> WslBoolean(a.toBoolean() || b.toBoolean()) }),
    AND(2, "and", "&&", operation = { a, b -> WslBoolean(a.toBoolean() && b.toBoolean()) }),
    EQ(3, "=", operation = { a, b -> WslBoolean(a == b) }),
    NEQ(3, "!=", operation = { a, b -> WslBoolean(a != b) }),
    GTE(4, ">=", operation = { a, b -> WslBoolean(a.compareWith(b) >= 0) }),
    LTE(4, "<=", operation = { a, b -> WslBoolean(a.compareWith(b) <= 0) }),
    GT(4, ">", operation = { a, b -> WslBoolean(a.compareWith(b) > 0) }),
    LT(4, "<", operation = { a, b -> WslBoolean(a.compareWith(b) < 0) }),
    CONTAINS(5, "contains", operation = ::contains),
    CONTAINSRE(5, "containsre", operation = { a, b -> WslBoolean(containsRegex(b.toText()).containsMatchIn(a.toText())) }),
    ADD(6, "+", operation = ::add),
    SUB(6, "-", operation = { a, b -> WslNumber(a.toNumber() - b.toNumber()) }),
    MULT(7, "*", operation = ::multiply),
    DIV(7, "/", operation = ::divide),
    ;

    fun getValue(
        value1: WslValue,
        value2: WslValue,
    ): WslValue = operation(value1, value2)
}

enum class WslPrefixUnaryOperator(
    vararg val symbols: String,
    private val operation: (WslValue) -> Boolean,
) {
    NOT("not", "!", operation = { !it.toBoolean() }),
    EXISTS("exists", operation = { !it.isNull() }),
    ;

    fun getValue(value: WslValue): WslValue = WslBoolean(operation(value))
}

private fun contains(
    value1: WslValue,
    value2: WslValue,
): WslValue =
    WslBoolean(
        if (value1.isMap()) {
            !value1.getProperty(value2.toText()).isNull()
        } else {
            value1.toText().contains(value2.toText(), ignoreCase = true)
        },
    )

/** The regex in [text], written as `/regex/` or `/regex/i` like the ones for matchre, or without the slashes. */
private fun containsRegex(text: String): Regex {
    val slashed = Regex("/(.*)/(i?)").matchEntire(text)
    return try {
        when {
            slashed == null -> Regex(text)
            slashed.groupValues[2].isEmpty() -> Regex(slashed.groupValues[1])
            else -> Regex(slashed.groupValues[1], RegexOption.IGNORE_CASE)
        }
    } catch (_: Exception) {
        throw WslRuntimeException("Invalid regex: $text")
    }
}

private fun add(
    value1: WslValue,
    value2: WslValue,
): WslValue =
    if (value1.isNumeric() && value2.isNumeric()) {
        WslNumber(value1.toNumber() + value2.toNumber())
    } else {
        WslString(value1.toText() + value2.toText())
    }

private fun multiply(
    value1: WslValue,
    value2: WslValue,
): WslValue {
    if (!value2.isNumeric()) {
        throw WslRuntimeException("Second argument to multiplication operator must be numeric")
    }
    return if (value1.isNumeric()) {
        WslNumber(value1.toNumber() * value2.toNumber())
    } else {
        WslString(value1.toText().repeat(value2.toNumber().toInt()))
    }
}

private fun divide(
    value1: WslValue,
    value2: WslValue,
): WslValue {
    val divisor = value2.toNumber()
    if (divisor == 0.0) {
        throw WslRuntimeException("Cannot divide by 0")
    }
    return WslNumber(value1.toNumber() / divisor)
}
