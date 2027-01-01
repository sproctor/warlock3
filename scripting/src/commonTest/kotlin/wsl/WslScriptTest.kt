package warlockfe.warlock3.scripting.wsl

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.core.prefs.repositories.VariableRepository
import warlockfe.warlock3.scripting.deleteTestTempPaths
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * End-to-end coverage of whole scripts: each test parses a small example script, runs it through
 * the interpreter the way [WslScriptInstance] would, and asserts on the values it computes (script
 * variables and echoed output).
 */
class WslScriptTest {
    @AfterTest
    fun deleteTempFiles() = deleteTestTempPaths()

    private suspend fun CoroutineScope.runScript(
        script: String,
        client: FakeWarlockClient = FakeWarlockClient(),
    ): WslContext {
        val context = buildTestContext(this, lines = parseScript(script), client = client)
        context.runToCompletion()
        return context
    }

    // --- arithmetic via the counter command ---

    @Test
    fun counterArithmeticChainsCorrectly() =
        runTest {
            // (10 + 5) * 2 - 6 = 24
            val ctx =
                backgroundScope.runScript(
                    """
                    counter set 10
                    counter add 5
                    counter multiply 2
                    counter subtract 6
                    """.trimIndent(),
                )
            assertEquals("24", ctx.lookupVariable("c")?.toText())
        }

    @Test
    fun divisionProducesDecimalResult() =
        runTest {
            val ctx = backgroundScope.runScript("var half %{10 / 4}")
            assertEquals("2.5", ctx.lookupVariable("half")?.toText())
        }

    // --- expression evaluation into variables ---

    @Test
    fun expressionRespectsOperatorPrecedence() =
        runTest {
            val ctx = backgroundScope.runScript("var result %{2 + 3 * 4}")
            assertEquals("14", ctx.lookupVariable("result")?.toText())
        }

    @Test
    fun parenthesesOverridePrecedence() =
        runTest {
            val ctx = backgroundScope.runScript("var result %{(2 + 3) * 4}")
            assertEquals("20", ctx.lookupVariable("result")?.toText())
        }

    @Test
    fun booleanLogicEvaluates() =
        runTest {
            val ctx = backgroundScope.runScript("var ok %{2 > 1 and 3 >= 3}")
            assertEquals("true", ctx.lookupVariable("ok")?.toText())
        }

    // --- strings ---

    @Test
    fun stringConcatenationAndRepeat() =
        runTest {
            val ctx =
                backgroundScope.runScript(
                    """
                    var greeting %{"hello, " + "world"}
                    var bar %{"ab" * 3}
                    """.trimIndent(),
                )
            assertEquals("hello, world", ctx.lookupVariable("greeting")?.toText())
            assertEquals("ababab", ctx.lookupVariable("bar")?.toText())
        }

    // --- control flow ---

    @Test
    fun ifThenElseTakesTheTrueBranch() =
        runTest {
            val ctx =
                backgroundScope.runScript(
                    """
                    var n 7
                    if n > 5 then var size big
                    else var size small
                    """.trimIndent(),
                )
            assertEquals("big", ctx.lookupVariable("size")?.toText())
        }

    @Test
    fun ifThenElseTakesTheFalseBranch() =
        runTest {
            val ctx =
                backgroundScope.runScript(
                    """
                    var n 3
                    if n > 5 then var size big
                    else var size small
                    """.trimIndent(),
                )
            assertEquals("small", ctx.lookupVariable("size")?.toText())
        }

    /** What [script] echoes when `n` is each of 1 to 4. */
    private suspend fun CoroutineScope.echoesFor(script: String): List<String> =
        (1..4).map { n ->
            val client = FakeWarlockClient()
            runScript("var n $n\n${script.trimIndent()}", client)
            client.printed.joinToString(" ") { it.toText() }
        }

    @Test
    fun oneBranchOfAnIfRuns() =
        runTest {
            val blocks =
                """
                if n = 1 { # a comment
                    echo a

                    echo b
                } else if (n = 2) {
                    echo c
                }

                # another comment
                else if n = 3 then echo d
                else {
                    echo e
                }
                echo end
                """
            assertEquals(listOf("a b end", "c end", "d end", "e end"), backgroundScope.echoesFor(blocks))
            val lines =
                """
                if n = 1 then echo a
                else if n = 2 then echo b
                else if n = 3 then echo c
                echo end
                """
            assertEquals(listOf("a end", "b end", "c end", "end"), backgroundScope.echoesFor(lines))
        }

    @Test
    fun aColonInAnElseIfDoesNotMakeALabel() =
        runTest {
            val script =
                """
                if("a:%n" = "a:1") then echo a
                else if("a:%n" = "a:2") then echo b
                else if("a:%n" = "a:3") {
                    echo c
                }else if("a:%n" = "a:4") {
                    echo d
                }
                """
            assertEquals(listOf("a", "b", "c", "d"), backgroundScope.echoesFor(script))
        }

    @Test
    fun anElseGoesWithTheIfItFollows() =
        runTest {
            val inner =
                """
                if n > 1 {
                    if n > 2 {
                        if n > 3 then echo a
                        else echo b
                    }
                    else echo c
                }
                echo end
                """
            assertEquals(listOf("end", "c end", "b end", "a end"), backgroundScope.echoesFor(inner))
            val outer =
                """
                if n > 1 {
                    if n > 2 then echo a
                } else echo b
                """
            assertEquals(listOf("b", "", "a", "a"), backgroundScope.echoesFor(outer))
        }

    @Test
    fun aBlockCanFollowThen() =
        runTest {
            val script =
                """
                if n = 1 then {
                    echo a
                } else if n = 2 then {
                    echo b
                } else {
                    echo c
                }
                echo end
                """
            assertEquals(listOf("a end", "b end", "c end", "c end"), backgroundScope.echoesFor(script))
        }

    @Test
    fun anIfCanFollowThen() =
        runTest {
            val commands =
                """
                if n > 1 then if n > 2 then if n > 3 then echo a
                echo end
                """
            assertEquals(listOf("end", "end", "end", "a end"), backgroundScope.echoesFor(commands))
            val oneElse =
                """
                if n > 1 then if n > 2 then echo a
                else echo b
                echo end
                """
            assertEquals(listOf("end", "b end", "a end", "a end"), backgroundScope.echoesFor(oneElse))
            // The first else goes with the nearest if, and the second with the one before it.
            val lines =
                """
                if n > 1 then if n > 3 then echo a
                else if n > 2 then echo b
                else echo c
                else echo d
                echo end
                """
            assertEquals(listOf("d end", "c end", "b end", "a end"), backgroundScope.echoesFor(lines))
            val blocks =
                """
                if n > 1 then if n > 3 {
                    echo a
                } else if n > 2 then {
                    echo b
                } else {
                    echo c
                } else {
                    echo d
                }
                echo end
                """
            assertEquals(listOf("d end", "c end", "b end", "a end"), backgroundScope.echoesFor(blocks))
            val inBlock =
                """
                if n > 1 then {
                    if n > 2 then if n > 3 then echo a
                } else echo b
                echo end
                """
            assertEquals(listOf("b end", "end", "end", "a end"), backgroundScope.echoesFor(inBlock))
        }

    @Test
    fun aScriptCanGoIntoAndOutOfABlock() =
        runTest {
            val script =
                """
                if n = 1 then goto inside
                if n = 2 {
                    gosub sub
                    echo back
                    goto done
                } else if n = 3 {
                    inside: echo inside
                } else {
                    echo else
                }
                echo after
                done: echo done
                exit
                sub:
                if true {
                    echo sub
                    return
                }
                """
            assertEquals(
                listOf("inside after done", "sub back done", "inside after done", "else after done"),
                backgroundScope.echoesFor(script),
            )
        }

    @Test
    fun aBlockCanBeALoop() =
        runTest {
            val ctx = backgroundScope.runScript("loop: if c < 5 {\ncounter add 1\ngoto loop\n}")
            assertEquals("5", ctx.lookupVariable("c")?.toText())
        }

    /** Runs [script] as the app does, and returns the client it ran in. */
    private suspend fun startScript(script: String): FakeWarlockClient {
        val client = FakeWarlockClient()
        val stopped = CompletableDeferred<Unit>()
        WslScriptInstance(
            id = 1,
            name = "test",
            file = null,
            variableRepository = VariableRepository(newTestConfigStore()),
            highlightRepository = FakeHighlightRepository(),
            nameRepository = FakeNameRepository(),
            scriptManager = FakeScriptManager(),
            soundPlayer = FakeSoundPlayer(),
            fileSystem = SystemFileSystem,
            content = script,
        ).start(client, "", onStop = { stopped.complete(Unit) }, commandHandler = { client.sendCommand(it) })
        stopped.await()
        return client
    }

    @Test
    fun aScriptWithWarningsStillRuns() =
        runTest {
            val client = startScript("put a\nexit\npt north\ngoto nowhere")
            assertEquals(listOf("a"), client.sentCommands)
            assertEquals(
                listOf("Warning: unknown command \"pt\" (line 3)", "Warning: there is no label \"nowhere\" (line 4)"),
                client.printed.map { it.toText() },
            )
        }

    @Test
    fun aScriptWithASyntaxErrorDoesNotStart() =
        runTest {
            for ((error, line) in listOf(
                "if true then if true put b" to 3,
                "if true then put b\nelse if true put c" to 4,
                "else if true then put b" to 3,
                "else put b" to 3,
                "if true {\nput b" to 3,
                "}" to 3,
            )) {
                // The error is where the script would never get to.
                val client = startScript("put a\nexit\n$error")
                assertEquals(emptyList(), client.sentCommands, error)
                assertContains(client.printed.single().toText(), "Syntax error: line $line:", message = error)
            }
        }

    @Test
    fun anErrorAfterElseIsReportedOnItsOwnLine() =
        runTest {
            for (script in listOf(
                "if false then echo a\nelse nonsense",
                "if false {\n} else if true then nonsense",
                "if true {\nnonsense\n}",
                "if true then if false then echo a\nelse nonsense",
            )) {
                val error = assertFailsWith<WslRuntimeException>(script) { backgroundScope.runScript(script) }
                assertEquals("Invalid command \"nonsense\" on line 2", error.reason)
            }
        }

    @Test
    fun loopSumsWithGotoAndConditional() =
        runTest {
            // Sums 1 + 2 + 3 + 4 + 5 = 15
            val ctx =
                backgroundScope.runScript(
                    """
                    counter set 0
                    var i 1
                    sum: counter add %i
                    var i %{i + 1}
                    if i <= 5 then goto sum
                    """.trimIndent(),
                )
            assertEquals("15", ctx.lookupVariable("c")?.toText())
        }

    @Test
    fun exitStopsExecutionEarly() =
        runTest {
            val ctx =
                backgroundScope.runScript(
                    """
                    var a 1
                    exit
                    var a 2
                    """.trimIndent(),
                )
            // The line after `exit` never runs, so `a` keeps its first value.
            assertEquals("1", ctx.lookupVariable("a")?.toText())
        }

    // --- end-to-end output ---

    @Test
    fun echoOutputsComputedValue() =
        runTest {
            val client = FakeWarlockClient()
            backgroundScope.runScript(
                """
                counter set 3
                counter multiply 7
                echo result is %c
                """.trimIndent(),
                client = client,
            )
            assertEquals(listOf("result is 21"), client.printed.map { it.toText() })
        }
}
