package warlockfe.warlock3.compose.util

import androidx.compose.ui.text.LinkAnnotation
import warlockfe.warlock3.core.client.WarlockAction
import warlockfe.warlock3.core.text.StyledString
import warlockfe.warlock3.core.text.WarlockStyle
import kotlin.test.Test
import kotlin.test.assertEquals

class StyledStringLinkTest {
    @Test
    fun onlyWebLinksInTheGamesTextCanBeClicked() {
        assertEquals(listOf("https://play.net"), linksIn("https://play.net"))
        assertEquals(emptyList(), linksIn("file:///etc/passwd"))
    }

    private fun linksIn(url: String): List<String> {
        val text =
            StyledString("click here", WarlockStyle.Link(WarlockAction.OpenLink(url)))
                .toAnnotatedString(emptyMap(), emptyMap(), {})
        return text.getLinkAnnotations(0, text.length).map { (it.item as LinkAnnotation.Url).url }
    }
}
