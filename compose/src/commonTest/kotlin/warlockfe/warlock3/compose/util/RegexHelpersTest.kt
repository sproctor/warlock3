package warlockfe.warlock3.compose.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RegexHelpersTest {
    @Test
    fun aValidPatternHasNoError() {
        assertNull(regexErrorMessage("an? (orc|kobold)"))
        assertNull(regexErrorMessage(""))
    }

    @Test
    fun anInvalidPatternReportsWhyItDidNotCompile() {
        val pattern = "an (orc"
        val thrown = runCatching { Regex(pattern) }.exceptionOrNull()

        val message = regexErrorMessage(pattern)

        assertTrue(!message.isNullOrBlank())
        assertEquals(thrown?.message, message)
    }
}
