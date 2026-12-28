package warlockfe.warlock3.scripting.wsl

import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.readByteArray

class WslScript(
    val name: String,
    private val file: Path?,
    private val fileSystem: FileSystem,
    // When set, the script is parsed from this in-memory string instead of [file] (e.g. an action
    // button's inline script). Exactly one of [content]/[file] is expected to be present.
    private val content: String? = null,
) {
    fun parse(): List<WslLine> =
        parseWsl(
            when {
                content != null -> content
                file != null -> fileSystem.source(file).buffered().use { it.readByteArray().decodeToString() }
                else -> throw WslParseException("Script \"$name\" has no source")
            },
        )
}

open class WslRuntimeException(
    val reason: String,
) : Exception(reason)

open class WslParseException(
    val reason: String,
) : Exception(reason)

data class WslLine(
    val lineNumber: Int,
    /** The labels as written: a variable in one is not filled in. */
    val labels: List<String>,
    val statement: WslStatement,
)

sealed class WslStatement {
    data class ConditionalStatement(
        val condition: WslExpression,
        val ifCommand: WslCommand,
        val elseCommand: WslCommand?,
    ) : WslStatement() {
        override suspend fun execute(context: WslContext) {
            if (condition.getValue(context).toBoolean()) {
                ifCommand.execute(context)
            } else {
                elseCommand?.execute(context)
            }
        }
    }

    data class WslCommand(
        val contents: List<WslCommandContent>,
    ) : WslStatement() {
        override suspend fun execute(context: WslContext) {
            context.executeCommand(contents.getText(context))
        }
    }

    abstract suspend fun execute(context: WslContext)
}

/** A piece of a command or of a quoted string. */
sealed class WslCommandContent {
    data class Text(
        val text: String,
    ) : WslCommandContent() {
        override fun getText(context: WslContext): String = text
    }

    /** The variable [name], written as [source]. */
    data class Variable(
        val name: String,
        val source: String,
    ) : WslCommandContent() {
        // As in Wrayth, an argument that wasn't given is empty, and any other name that isn't set is
        // left as it was written.
        override fun getText(context: WslContext): String =
            context.lookupVariable(name)?.toText() ?: if (name.length == 1 && name[0] in '0'..'9') "" else source
    }

    data class Expression(
        val expression: WslExpression,
    ) : WslCommandContent() {
        override fun getText(context: WslContext): String = expression.getValue(context).toText()
    }

    abstract fun getText(context: WslContext): String
}

internal fun List<WslCommandContent>.getText(context: WslContext): String = joinToString("") { it.getText(context) }
