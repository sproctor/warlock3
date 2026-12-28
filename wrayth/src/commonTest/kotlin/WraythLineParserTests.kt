import warlockfe.warlock3.wrayth.protocol.MarkupListener
import warlockfe.warlock3.wrayth.protocol.StartElement
import warlockfe.warlock3.wrayth.protocol.WraythLineParser
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Each test gives a line and what the parser should report for it: `[text]`, `+tag{attribute=value}` for
 * a start tag and `-tag` for an end tag.
 */
class WraythLineParserTests {
    @Test
    fun plainText() {
        check("", "")
        check("You see an orc.", "[You see an orc.]")
        check("café ’tis", "[café ’tis]")
    }

    @Test
    fun tags() {
        check("<b>an orc</b>", "+b{} [an orc] -b")
        check("<pushBold/>an orc<popBold/>.", "+pushBold{} -pushBold [an orc] +popBold{} -popBold [.]")
        check("a <b>b</b> c", "[a ] +b{} [b] -b [ c]")
        // Pairing tags up is not the parser's job.
        check("</b><b>", "-b +b{}")
    }

    @Test
    fun attributes() {
        check("<a exist=\"123\" noun='orc'>", "+a{exist=123, noun=orc}")
        check("<a exist = \"123\"  noun\t=\t'orc' />", "+a{exist=123, noun=orc} -a")
        check("<a noun=\"\"/>", "+a{noun=} -a")
        // With no value, the attribute's name is the value.
        check("<style id=\"ROOMNAME\" bold/>", "+style{bold=bold, id=ROOMNAME} -style")
        check("<nav rm/>", "+nav{rm=rm} -nav")
        // The last of a repeated attribute wins.
        check("<nav rm='1' rm='2'/>", "+nav{rm=2} -nav")
    }

    @Test
    fun angleBracketsInAttributeValues() {
        check("<d cmd=\"look in <chest>\">look</d>", "+d{cmd=look in <chest>} [look] -d")
        check("<d cmd='a/>b'/>", "+d{cmd=a/>b} -d")
    }

    @Test
    fun unescapedQuotesInAttributeValues() {
        check("<a noun=\" - [\"Kertigen's Honor\"]\">x", "+a{noun= - [\"Kertigen's Honor\"]} [x]")
        check("<a noun=' - Kertigen's Honor' id='1'>x", "+a{id=1, noun= - Kertigen's Honor} [x]")
    }

    @Test
    fun entities() {
        check("&lt;1&gt; &amp; &quot;2&quot; &apos;&#51;&#x33;", "[<1> & \"2\" '33]")
        check("<d cmd=\"go &lt;north&gt; &amp; south\"/>", "+d{cmd=go <north> & south} -d")
    }

    @Test
    fun anAmpersandThatIsNotAnEntityIsText() {
        check("this & that", "[this & that]")
        check("this &that; &", "[this &that; &]")
        check("a & b <b>&</b> c; d", "[a & b ] +b{} [&] -b [ c; d]")
    }

    @Test
    fun commentsAreSkipped() {
        check("before<!-- <b>hidden</b> -->after", "[before] [after]")
        check("<!-- never closed", "[<!-- never closed]")
        check("<!-->", "[<!-->]")
    }

    @Test
    fun whatIsNotAWellFormedTagIsText() {
        for (text in listOf(
            "<",
            "a < b > c",
            "I <3 you",
            "HP <50>",
            "<>",
            "</>",
            "<<<",
            "<b",
            "<b /",
            "<b / >",
            "<b !>",
            "<d cmd=go>",
            "<d cmd=>",
            "<d cmd=\"go>",
            "</",
        )) {
            check(text, "[$text]")
        }
    }

    @Test
    fun aMalformedTagDoesNotHideTheTagsAfterIt() {
        check("a < b <b>c</b>", "[a < b ] +b{} [c] -b")
        check("<<b>c", "[<] +b{} [c]")
        check("<d cmd=\"go <b>c</b>", "[<d cmd=\"go ] +b{} [c] -b")
    }

    private fun check(
        line: String,
        expected: String,
    ) {
        val seen = mutableListOf<String>()
        val recorder =
            object : MarkupListener {
                override fun startTag(element: StartElement) {
                    val attributes = element.attributes.entries.sortedBy { it.key }
                    seen += attributes.joinToString(prefix = "+${element.name}{", postfix = "}")
                }

                override fun endTag(name: String) {
                    seen += "-$name"
                }

                override fun text(text: String) {
                    seen += "[$text]"
                }
            }
        WraythLineParser(line, recorder).parse()
        assertEquals(expected, seen.joinToString(" "), "parsing: $line")
    }
}
