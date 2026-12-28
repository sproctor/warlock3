package warlockfe.warlock3.core.macro

import warlockfe.warlock3.core.macro.MacroToken.At
import warlockfe.warlock3.core.macro.MacroToken.Command
import warlockfe.warlock3.core.macro.MacroToken.Entity
import warlockfe.warlock3.core.macro.MacroToken.Text
import warlockfe.warlock3.core.macro.MacroToken.Variable
import kotlin.test.Test
import kotlin.test.assertEquals

class MacroParserTest {
    @Test
    fun text() {
        check("")
        check("look", Text("look"))
        check("say  Hello, world!", Text("say  Hello, world!"))
        check("a}b", Text("a}b"))
        check("say \uD83D\uDE00 é", Text("say \uD83D\uDE00 é"))
    }

    @Test
    fun entities() {
        check("\\xup\\r\\?", Entity('x'), Text("up"), Entity('r'), Entity('?'))
        // A backslash takes whatever follows it, so these do not start a variable or a command.
        check("\\%a\\{b\\@\\\\", Entity('%'), Text("a"), Entity('{'), Text("b"), Entity('@'), Entity('\\'))
        // With nothing after it to take, it is text.
        check("a\\", Text("a\\"))
        check("\\\uD83D\uDE00", Text("\\\uD83D\uDE00"))
    }

    @Test
    fun at() {
        check("say @ to", Text("say "), At, Text(" to"))
        check("@@", At, At)
    }

    @Test
    fun variables() {
        check("get %weapon%!", Text("get "), Variable("weapon"), Text("!"))
        check("%_a.B9%%c%", Variable("_a.B9"), Variable("c"))
        // The closing % is optional when something that can't be in a name follows.
        check("get %weapon now", Text("get "), Variable("weapon"), Text(" now"))
        check("get %weapon", Text("get "), Variable("weapon"))
    }

    @Test
    fun percentSigns() {
        check("100%% sure", Text("100% sure"))
        // A lone % looks for its variable's name further on, dropping what is in between.
        check("100% sure", Text("100"), Variable("sure"))
        check("100% !%5", Text("100%5"))
        check("100%", Text("100"))
        check("100% \uD83D\uDE00!", Text("100"))
    }

    @Test
    fun commands() {
        check("{PageUp}", Command("pageup"))
        check("a{copy}b", Text("a"), Command("copy"), Text("b"))
        // Everything up to the closing brace is the command.
        check("{ a %b% \\r @ {c}}", Command(" a %b% \\r @ {c"), Text("}"))
        check("{copy", Command("copy"))
        check("a{}b{", Text("ab"))
    }

    private fun check(
        macro: String,
        vararg expected: MacroToken,
    ) {
        assertEquals(expected.toList(), parseMacro(macro), "parsing: $macro")
    }
}
