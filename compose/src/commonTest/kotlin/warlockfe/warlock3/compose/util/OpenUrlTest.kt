package warlockfe.warlock3.compose.util

import com.eygraber.uri.Uri
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenUrlTest {
    @Test
    fun aLinkThatIsNotAWebLinkIsIgnored() {
        openUrl(Uri.parse("warlock-test:nothing"))
    }

    @Test
    fun onlyHttpAndHttpsAreWebLinks() {
        assertTrue(Uri.parse("http://play.net").isWebLink())
        assertTrue(Uri.parse("HTTPS://play.net").isWebLink())
        assertFalse(Uri.parse("file:///etc/passwd").isWebLink())
        assertFalse(Uri.parse("play.net").isWebLink())
    }
}
