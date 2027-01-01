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
    val labels: List<String>,
    val statement: WslStatement,
)

/** Where a goto goes when there is no such label. */
internal const val LABEL_ERROR = "labelError"

sealed class WslStatement {
    /**
     * An `if` with every `else if` and `else` that belongs to it. Lines are indexes into the script, and [end] is
     * the one after the whole statement.
     */
    data class If(
        val branches: List<Branch>,
        val end: Int,
    ) : WslStatement() {
        /**
         * What to do when [condition] holds, or when no branch before it did if that is null: run
         * [command], which is another `if` or a [WslCommand], or the block that starts after [line] if that is null.
         */
        data class Branch(
            val line: Int,
            val condition: WslExpression?,
            val command: WslStatement?,
        )

        override suspend fun execute(context: WslContext) {
            for (branch in branches) {
                // An error in the condition or the command is then reported on the right line.
                context.enterLine(branch.line)
                if (branch.condition == null || branch.condition.getValue(context).toBoolean()) {
                    if (branch.command != null) {
                        // First, as the command can itself go somewhere.
                        context.goto(end)
                        branch.command.execute(context)
                    }
                    return
                }
            }
            context.goto(end)
        }
    }

    /** The `}` of a block, which goes past any `else if` or `else` after it. */
    data class Jump(
        val target: Int,
    ) : WslStatement() {
        override suspend fun execute(context: WslContext) = context.goto(target)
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
