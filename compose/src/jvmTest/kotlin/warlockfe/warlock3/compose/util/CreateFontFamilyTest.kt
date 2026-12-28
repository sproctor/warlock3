package warlockfe.warlock3.compose.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class CreateFontFamilyTest {
    // Every row of a window is laid out again when its font family compares unequal to the last one.
    @Test
    fun aFontAskedForAgainIsTheSameFont() {
        assertEquals(createFontFamily("Noto Sans"), createFontFamily("Noto Sans"))
        assertNotEquals(createFontFamily("Noto Sans"), createFontFamily("Noto Serif"))
    }
}
