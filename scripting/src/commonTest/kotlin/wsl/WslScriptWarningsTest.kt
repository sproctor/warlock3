package warlockfe.warlock3.scripting.wsl

import kotlin.test.Test
import kotlin.test.assertEquals

class WslScriptWarningsTest {
    private fun check(vararg scripts: Pair<String, List<String>>) {
        for ((script, warnings) in scripts) {
            assertEquals(warnings, parseWsl(script).warnings(), script)
        }
    }

    @Test
    fun unknownCommands() =
        check(
            "put a\nPUT b\n\n# comment\nlabel:\n%{1 + 1}" to emptyList(),
            "put a\npt north" to listOf("Warning: unknown command \"pt\" (line 2)"),
            "a: Pt north\npt south\nct" to
                listOf(
                    "Warning: unknown command \"Pt\" (line 1)",
                    "Warning: unknown command \"pt\" (line 2)",
                    "Warning: unknown command \"ct\" (line 3)",
                ),
            "pt a\nput b\npt c" to listOf("Warning: unknown command \"pt\" (lines 1, 3)"),
            "if_1 if_2 pt a\nif_0\nif_3 put a" to listOf("Warning: unknown command \"pt\" (line 1)"),
        )

    @Test
    fun missingLabels() =
        check(
            "hunt:\ngoto hunt\ngoto HUNT: now\ngosub hunt a b\nmatch hunt text\nmatchre hunt /text/" to emptyList(),
            "goto a\ngosub b: c\nmatch c text\nmatchre d: /text/\nif_1 goto a" to
                listOf(
                    "Warning: there is no label \"a\" (lines 1, 5)",
                    "Warning: there is no label \"b\" (line 2)",
                    "Warning: there is no label \"c\" (line 3)",
                    "Warning: there is no label \"d\" (line 4)",
                ),
            // Everything but a gosub goes to labelError instead.
            "goto a\nmatch b text\ngosub c\nlabelerror:" to listOf("Warning: there is no label \"c\" (line 3)"),
        )

    @Test
    fun whatDependsOnAVariableIsNotChecked() =
        check(
            "goto %next\ngosub a%b% c\nmatch %{a} text\n%command north\np%t north\n%a goto b" to emptyList(),
            "match a %text" to listOf("Warning: there is no label \"a\" (line 1)"),
        )

    @Test
    fun everyBranchOfAnIfIsChecked() =
        check(
            "if true then aa\nelse if true then bb\nelse cc" to
                listOf(
                    "Warning: unknown command \"aa\" (line 1)",
                    "Warning: unknown command \"bb\" (line 2)",
                    "Warning: unknown command \"cc\" (line 3)",
                ),
            "if true then if true then aa\nelse bb\nelse cc" to
                listOf(
                    "Warning: unknown command \"aa\" (line 1)",
                    "Warning: unknown command \"bb\" (line 2)",
                    "Warning: unknown command \"cc\" (line 3)",
                ),
            "if true {\naa\n} else {\ngoto bb\n}" to
                listOf("Warning: unknown command \"aa\" (line 2)", "Warning: there is no label \"bb\" (line 4)"),
        )
}
