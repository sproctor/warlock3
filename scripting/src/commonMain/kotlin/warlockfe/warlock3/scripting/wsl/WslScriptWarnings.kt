package warlockfe.warlock3.scripting.wsl

import warlockfe.warlock3.core.util.splitFirstWord

// Stands for a variable or expression, whose value isn't known until the script gets to it.
private const val UNKNOWN = '\u0000'

/**
 * Messages about the commands and labels in a script that don't exist. They are no more than warnings
 * because, as in Wrayth, such a line only stops the script when it gets there.
 */
internal fun List<WslLine>.warnings(): List<String> {
    val labels = flatMap { it.labels }.mapTo(HashSet()) { it.lowercase() }
    val linesByProblem = mutableMapOf<String, MutableList<Int>>()

    fun check(
        lineNumber: Int,
        command: String,
    ) {
        val (word, rest) = command.splitFirstWord()
        val name = word.lowercase()
        if (name.isEmpty() || UNKNOWN in name) return
        val problem =
            when (name) {
                in argumentConditions -> {
                    return check(lineNumber, rest.orEmpty())
                }

                "goto", "gosub", "match", "matchre" -> {
                    val label =
                        rest
                            .orEmpty()
                            .splitFirstWord()
                            .first
                            .removeSuffix(":")
                    val found = label.lowercase() in labels || (name != "gosub" && LABEL_ERROR.lowercase() in labels)
                    if (found || label.isEmpty() || UNKNOWN in label) return
                    "there is no label \"$label\""
                }

                in wslCommands -> {
                    return
                }

                else -> {
                    "unknown command \"$word\""
                }
            }
        linesByProblem.getOrPut(problem) { mutableListOf() } += lineNumber
    }

    fun check(
        lineNumber: Int,
        statement: WslStatement,
    ) {
        when (statement) {
            is WslStatement.WslCommand -> {
                check(lineNumber, statement.knownText())
            }

            is WslStatement.If -> {
                statement.branches.forEach { it.command?.let { command -> check(it.line + 1, command) } }
            }

            is WslStatement.Jump -> {}
        }
    }

    forEach { check(it.lineNumber, it.statement) }
    return linesByProblem.map { (problem, lines) ->
        "Warning: $problem (${if (lines.size == 1) "line" else "lines"} ${lines.joinToString()})"
    }
}

private fun WslStatement.WslCommand.knownText(): String =
    contents.joinToString("") { if (it is WslCommandContent.Text) it.text else UNKNOWN.toString() }
