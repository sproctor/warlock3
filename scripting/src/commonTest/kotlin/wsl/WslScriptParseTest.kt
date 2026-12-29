package warlockfe.warlock3.scripting.wsl

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import warlockfe.warlock3.scripting.testTempPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WslScriptParseTest {
    private fun parse(
        name: String,
        content: String,
    ): List<WslLine> {
        val path = testTempPath("wsltest-$name", ".wsl")
        SystemFileSystem.sink(path).buffered().use { it.writeString(content) }
        try {
            return WslScript(name, path, SystemFileSystem).parse()
        } finally {
            SystemFileSystem.delete(path)
        }
    }

    /** Joins the literal text portions of a command, mirroring how it would be assembled. */
    private fun WslStatement.commandText(): String {
        val command = this as WslStatement.WslCommand
        return command.contents
            .filterIsInstance<WslCommandContent.Text>()
            .joinToString("") { it.text }
    }

    @Test
    fun parsesSingleCommand() {
        val lines = parse("single", "echo hello")
        assertEquals(1, lines.size)
        assertTrue(lines[0].labels.isEmpty())
        assertEquals("echo hello", lines[0].statement.commandText())
    }

    @Test
    fun parsesMultipleLines() {
        val lines = parse("multi", "echo one\necho two\necho three")
        assertEquals(3, lines.size)
        assertEquals("echo one", lines[0].statement.commandText())
        assertEquals("echo two", lines[1].statement.commandText())
        assertEquals("echo three", lines[2].statement.commandText())
    }

    @Test
    fun parsesLabel() {
        val lines = parse("label", "start: echo hi")
        assertEquals(1, lines.size)
        assertEquals(listOf("start"), lines[0].labels)
        assertEquals("echo hi", lines[0].statement.commandText())
    }

    @Test
    fun parsesMultipleLabels() {
        val lines = parse("labels", "a: b: echo hi")
        assertEquals(listOf("a", "b"), lines[0].labels)
    }

    @Test
    fun parsesComment() {
        val lines = parse("comment", "# this is a comment\necho hi")
        assertEquals(2, lines.size)
        // The comment line parses to an empty command
        assertEquals("", lines[0].statement.commandText())
        assertEquals("echo hi", lines[1].statement.commandText())
    }

    @Test
    fun parsesIfThen() {
        val lines = parse("ifthen", "if 1 = 1 then echo yes")
        assertEquals(1, lines.size)
        val statement = lines[0].statement
        assertTrue(statement is WslStatement.If)
        assertEquals(
            "echo yes",
            statement.branches
                .single()
                .command
                ?.commandText(),
        )
    }

    @Test
    fun parsesIfThenElse() {
        val lines = parse("ifelse", "if 1 = 1 then echo yes\nelse echo no")
        // The else keeps its own, empty, line, so that a line's place in the list is its number.
        assertEquals(2, lines.size)
        assertEquals("", lines[1].statement.commandText())
        val statement = lines[0].statement
        assertTrue(statement is WslStatement.If)
        assertEquals(listOf("echo yes", "echo no"), statement.branches.map { it.command?.commandText() })
        assertNull(statement.branches.last().condition)
    }

    @Test
    fun parsesVariableInCommand() {
        val lines = parse("var", "echo %foo%")
        val command = lines[0].statement as WslStatement.WslCommand
        val variable = command.contents.filterIsInstance<WslCommandContent.Variable>().single()
        assertEquals("foo", variable.name)
    }

    @Test
    fun parsesDoublePercent() {
        val lines = parse("doublepercent", "echo 50%%")
        // %% escapes to a literal %
        assertEquals("echo 50%", lines[0].statement.commandText())
    }

    @Test
    fun parsesExpressionInCommand() {
        val lines = parse("expr", "echo %{1 + 2}")
        val command = lines[0].statement as WslStatement.WslCommand
        assertEquals(1, command.contents.filterIsInstance<WslCommandContent.Expression>().size)
    }

    @Test
    fun emptyExpressionThrows() {
        assertFailsWith<WslParseException> {
            parse("emptyexpr", "echo %{}")
        }
    }

    @Test
    fun elseBelongsToTheIfAboveIt() {
        val lines = parse("elsegap", "if false then echo yes\n\n# comment\nelse echo no\necho after")
        assertEquals(2, (lines[0].statement as WslStatement.If).branches.size)
        assertEquals("echo after", lines[4].statement.commandText())
        for (script in listOf(
            "else echo no",
            "if false then echo a\necho b\nelse echo no",
            "if false then echo a\nelse echo b\nelse echo c",
            "if false then echo a\nlabel:\nelse echo b",
            "if false {\nelse echo b\n}",
            "if false {\n} else {\n} else {\n}",
            "elseif true then echo a",
            "if false then echo a\nelse echo b\nelseif true then echo c",
            "if false {\n} else {\n} elseif true {\n}",
        )) {
            assertFailsWith<WslParseException>(script) { parse("badelse", script) }
        }
    }

    @Test
    fun syntaxErrorsSayWhereTheyAre() {
        val errors =
            mapOf(
                "echo ok\nif true echo yes" to "Syntax error: line 2: expected \"then\" or \"{\" at: echo yes",
                "if (1 = 1 then echo yes" to "Syntax error: line 1: expected \")\" at: then echo yes",
                "if \"a then echo yes" to "Syntax error: line 1: expected \"\"\" at: the end of the line",
                "if 1 = then echo yes" to "Syntax error: line 1: expected a value at: then echo yes",
                "echo %{1 + 2" to "Syntax error: line 1: expected \"}\" at: the end of the line",
                "echo %{1.2.3}" to "Syntax error: line 1: \"1.2.3\" is not a number at: }",
                "if true then if true then put a" to
                    "Syntax error: line 1: an \"if\" can't follow \"then\", put it in \"{ }\" at: if true then put a",
                "if true then {\n}" to "Syntax error: line 1: \"{\" can't follow \"then\", use it in place of \"then\" at: {",
                "if true then put a\nelse if true then put b" to
                    "Syntax error: line 2: \"else if\" has to be written \"elseif\" at: if true then put b",
                "if true {\n} else if true {\n}" to
                    "Syntax error: line 2: \"else if\" has to be written \"elseif\" at: if true {",
                "if true { put a }" to "Syntax error: line 1: expected nothing after \"{\" at: put a }",
                "if true {\n} put a" to "Syntax error: line 2: expected \"elseif\", \"else\" or nothing after \"}\" at: put a",
                "if true {\n}\n}" to "Syntax error: line 3: \"}\" without a \"{\" before it at: the end of the line",
                "if true {\n} else {\nput a" to "Syntax error: line 2: \"{\" without a \"}\" after it",
            )
        for ((script, message) in errors) {
            assertEquals(message, assertFailsWith<WslParseException>(script) { parse("error", script) }.reason)
        }
    }

    @Test
    fun aLabelIsAnythingUpToAColon() {
        for (label in listOf("a-b", "l'ab", "%foo", "x%foo%", "100%", "%{foo}", "if", "else")) {
            val alone = parse("label", "$label:").single()
            assertEquals(listOf(label), alone.labels)
            assertEquals("", alone.statement.commandText())
            val withCommand = parse("label", "$label: put x").single()
            assertEquals(listOf(label), withCommand.labels)
            assertEquals("put x", withCommand.statement.commandText())
        }
    }

    @Test
    fun aColonAfterASpaceOrParenthesisDoesNotMakeALabel() {
        for (line in listOf("put say hello:", "put a:b", "(a): put x", "a(b): put x", "if(\"a:b\" = \"a:b\") then put x")) {
            assertEquals(emptyList(), parse("nolabel", line).single().labels, line)
        }
    }

    @Test
    fun punctuationAfterAVariableIsText() {
        fun contentsOf(line: String) = (parse("punctuation", line).single().statement as WslStatement.WslCommand).contents
        for (after in listOf(",", ":", "!", "-")) {
            assertEquals(
                listOf(WslCommandContent.Text("get "), WslCommandContent.Variable("item", source = "%item"), WslCommandContent.Text(after)),
                contentsOf("get %item$after"),
            )
        }
        assertEquals(listOf(WslCommandContent.Variable("a.b", source = "%a.b%")), contentsOf("%a.b%"))
        assertEquals(listOf(WslCommandContent.Variable("item.", source = "%item.")), contentsOf("%item."))
    }

    @Test
    fun aCommandIsTheRestOfTheLineEvenWithElseInIt() {
        val statement = parse("elseword", "if true then put a else put b").single().statement as WslStatement.If
        assertEquals(
            "put a else put b",
            statement.branches
                .single()
                .command
                ?.commandText(),
        )
    }

    @Test
    fun readsFilesFromWindows() {
        val lines = parse("windows", "\uFEFF# comment\r\nstart:\r\necho hi\r\n")
        assertEquals(listOf("", "", "echo hi", ""), lines.map { it.statement.commandText() })
        assertEquals(listOf("start"), lines[1].labels)
    }
}
