package warlockfe.warlock3.compose.util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebLinkTest {
    @Test
    fun onlyHttpAndHttpsAreWebLinks() {
        assertTrue(isWebLink("http://play.net"))
        assertTrue(isWebLink("HTTPS://play.net"))
        assertFalse(isWebLink("file:///etc/passwd"))
        assertFalse(isWebLink("play.net"))
    }
}
