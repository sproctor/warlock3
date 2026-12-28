package warlockfe.warlock3.compose.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import kotlin.test.Test
import kotlin.test.assertEquals

/** Each test gives a line with the links that should be found in it marked `{{like this}}`. */
class LinkFinderTest {
    @Test
    fun addresses() {
        check("{{https://gswiki.play.net/Lich:Software/Installation}}")
        check("See {{http://store.play.net/store/purchase/GS}} for more")
        check("{{https://example.com:8080/a_b/~c?p=252347&q=a+b%20c#top}}")
        check("Go to {{www.play.net}} or {{HTTPS://Play.Net/dr}} now")
    }

    @Test
    fun textWithoutLinks() {
        check("")
        check("You see an orc.")
        check("http:// www. https://. www.. http")
        check("druby://::1:50125 ftp://example.com file:///etc/passwd")
        check("awww.cute xhttp://example.com")
    }

    @Test
    fun punctuationAfterALinkIsNotPartOfIt() {
        for (after in listOf(".", ",", ";", ":", "!", "?", "'", "\"", ".\"", "...", "?!", " ", "\t", ">", "<")) {
            check("{{http://example.com/a}}$after")
            check("{{http://example.com/a}}$after then more")
        }
    }

    @Test
    fun punctuationInsideALinkIsPartOfIt() {
        check("{{http://example.com/a,b;c:d!e'f.html?g}}")
        check("{{http://example.com/a/}}.")
    }

    @Test
    fun aClosingBracketIsPartOfALinkOnlyWhenItsOpenerIs() {
        check("(see {{http://example.com/a}})")
        check("(see {{http://example.com/a}}).")
        check("[{{http://example.com/a}}]")
        check("{{https://example.com/Orc_(monster)}} and more")
        check("({{https://example.com/Orc_(monster)}})")
        check("{{https://example.com/a(b}}")
        check("{{https://example.com/a}}(")
    }

    @Test
    fun markedLinksOpenTheirAddress() {
        val text = AnnotatedString("www.play.net and https://play.net")

        assertEquals(listOf("http://www.play.net", "https://play.net"), markedUrls(text))
    }

    @Test
    fun textThatIsAlreadyALinkIsLeftAlone() {
        val text =
            buildAnnotatedString {
                append("www.play.net and www.example.com")
                addLink(LinkAnnotation.Url("https://game.link"), 0, 12)
            }

        assertEquals(listOf("https://game.link", "http://www.example.com"), markedUrls(text))
    }

    private fun markedUrls(text: AnnotatedString): List<String> {
        val marked =
            buildAnnotatedString {
                append(text)
                markLinks(text, emptyMap())
            }
        return marked.getLinkAnnotations(0, marked.length).map { (it.item as LinkAnnotation.Url).url }
    }

    private fun check(marked: String) {
        val line = marked.replace("{{", "").replace("}}", "")
        val found = StringBuilder(line)
        for (range in findLinks(line).reversed()) found.insert(range.last + 1, "}}").insert(range.first, "{{")
        assertEquals(marked, found.toString())
    }
}
