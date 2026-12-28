package warlockfe.warlock3.compose.util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenUrlTest {
    @Test
    fun aLinkThatIsNotAWebLinkIsIgnored() {
        openUrl("warlock-test:nothing")
    }

    @Test
    fun onlyHttpAndHttpsAreWebLinks() {
        assertTrue(isWebLink("http://play.net"))
        assertTrue(isWebLink("HTTPS://play.net"))
        assertFalse(isWebLink("file:///etc/passwd"))
        assertFalse(isWebLink("play.net"))
    }
}
