package warlockfe.warlock3.scripting.wsl

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.core.client.SendCommandType
import warlockfe.warlock3.core.prefs.repositories.VariableRepository
import warlockfe.warlock3.scripting.deleteTestTempPaths
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Scripts and what they sent when they were run in Wrayth 1.0.1.28. Do not change an expected value
 * because our engine gives another: run the script in the real client (`utils/wrayth-lab`) first.
 */
class WraythCompatibilityTest {
    @AfterTest
    fun deleteTempFiles() = deleteTestTempPaths()

    @Test
    fun variables() =
        check(
            "one two",
            "put %foo%" to "bar",
            "put %foo z" to "bar z",
            "put %foo" to "bar",
            "put [%foo%%foo%]" to "[barbar]",
            "put [%1%2]" to "[one2]",
            "put %1%a" to "onea",
            "put %nope%" to "%nope%",
            "put %nope x" to "%nope x",
            "put %1foo" to "%1foo",
            "put %foo%." to "bar.",
            "put %foo." to "%foo.",
            "put %foo.%" to "%foo.%",
            "setvariable foo. dotted\nput %foo. x\nput %foo.%\nput %foo%" to "dotted x\ndotted\nbar",
            "put %4 | %9 | %c | %s |" to "|  | 0 |  |",
        )

    @Test
    fun percentSigns() =
        check(
            "",
            "put 100% sure" to "100% sure",
            "put 50%\nput next" to "50%\nnext",
            "put %% z" to "% z",
            "put 50%%" to "50%",
            "put %%foo% z" to "%foo% z",
            "put %foo%% z" to "bar% z",
            "put %%%foo% z" to "%bar z",
            "put % foo% z" to "% foo% z",
        )

    @Test
    fun comments() =
        check(
            "",
            "# a\n; b\n ;c\n  # d\n;\nput x # not one" to "x # not one",
        )

    @Test
    fun arguments() {
        val script = "put %1 | %2 | %3 | %4\nif_3 put three\nif_4 put four"
        check("one \"two three\" four", script to "one | two three | four | \nthree")
        check("a  b \"\" c", script to "a | b |  | c\nthree\nfour")
    }

    @Test
    fun ifWithANumber() {
        val script = "if_0 put any\nif_1 put one\nIF_2 PUT two\nif_1 if_2 put both\nif_1\nput end"
        check("", script to "end")
        check("a", script to "any\none\nend")
        check("a b", script to "any\none\ntwo\nboth\nend")
        check("a", "shift\nif_0 put any\nput end" to "end")
    }

    @Test
    fun labels() =
        check(
            "a",
            "goto a-b\na-b:\nput x" to "x",
            "goto l'ab\nput bad\nl'ab:\nput x" to "x",
            "goto two!\nput bad\n  two!:  \nput x" to "x",
            "goto 5\nput bad\n5:\nput x" to "x",
            "goto ONE:\nput bad\none:\nput x" to "x",
            "goto one two\nput bad\none:\nput x" to "x",
            "goto L%c\nput bad\nL0:\nput x" to "x",
            // A label is plain text. Scripts check for a variable by going to a label that names it,
            // which is there to be found only for as long as the variable isn't set.
            "goto xbar\nput bad\nx%foo%:\nput bad\nlabelerror:\nput x" to "x",
            "goto x%foo\nput bad\nx%foo:\nput bad\nxbar:\nput x" to "x",
            "goto x%nope\nput bad\nx%nope:\nput x" to "x",
            "goto dup\ndup:\nput first\nexit\ndup:\nput second" to "first",
            "goto nowhere\nput bad\nlabelerror:\nput x" to "x",
        )

    @Test
    fun counter() =
        check(
            "",
            "counter add\ncounter add 5\nput %c" to "6",
            "counter set 12\ncounter divide 5\nput %c" to "2",
            "counter set 7\ncounter divide 2\nput %c" to "3",
            "counter set 4\ncounter multiply 3\ncounter subtract\nput %c" to "11",
            "counter set -3\nput %c" to "-3",
            "counter set 1.5\nput %c" to "1",
        )

    @Test
    fun save() =
        check(
            "",
            "save hello there\nput %s" to "hello",
            "save \"q r\"\nput %s" to "q r",
            "save x\nsave\nput [%s ]" to "[ ]",
            "save %c\nput %s" to "0",
        )

    @Test
    fun setVariable() =
        check(
            "one",
            "setvariable foo new value\nput %foo%" to "new value",
            "setvariable y%1 dyn\nput %yone%" to "dyn",
            "setvariable foo x\ndeletevariable foo\nput %foo%" to "%foo%",
            "setvariable c 5\nput %c" to "0",
        )

    @Test
    fun commandLines() =
        check(
            "",
            "  put indented\n\tput tab\nPUT upper\n\n   \nput end" to "indented\ntab\nupper\nend",
            "put a;put b" to "a;put b",
            "put it's" to "it's",
            "put a\nbogus thing\nput b" to "a",
            "put a\nlab:x\nput b" to "a",
        )

    /**
     * Runs each script with [arguments] and checks the commands that it sent, one to a line. Spaces at
     * the end of a command are not compared: Wrayth sends them, we don't, and the game ignores them.
     */
    private fun check(
        arguments: String,
        vararg scripts: Pair<String, String>,
    ) = runTest {
        for ((script, expected) in scripts) {
            val client = FakeWarlockClient()
            val variables = VariableRepository(newTestConfigStore())
            variables.put("testchar", "foo", "bar")
            val stopped = CompletableDeferred<Unit>()
            WslScriptInstance(
                id = 1,
                name = "test",
                file = null,
                variableRepository = variables,
                highlightRepository = FakeHighlightRepository(),
                nameRepository = FakeNameRepository(),
                scriptManager = FakeScriptManager(),
                soundPlayer = FakeSoundPlayer(),
                fileSystem = SystemFileSystem,
                content = script,
            ).start(client, arguments, onStop = { stopped.complete(Unit) }) {
                client.sendCommand(it)
                // Not COMMAND, which would have the script wait for a prompt after two of them.
                SendCommandType.ACTION
            }
            stopped.await()
            val expectedCommands = expected.lines().map { it.trimEnd() }
            assertEquals(expectedCommands, client.sentCommands.map { it.trimEnd() }, "running with \"$arguments\":\n$script")
        }
    }
}
