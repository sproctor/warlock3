package warlockfe.warlock3.compose.util

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import java.util.concurrent.ConcurrentHashMap

// Two families made from the same name are not equal, and text whose family is not equal to the last
// one is laid out again, so each name has to keep getting the same family.
private val systemFontFamilies = ConcurrentHashMap<String, FontFamily>()

@OptIn(ExperimentalTextApi::class)
actual fun createFontFamily(familyName: String): FontFamily =
    when (familyName) {
        "Default" -> FontFamily.Default
        "Serif" -> FontFamily.Serif
        "SansSerif" -> FontFamily.SansSerif
        "Monospace" -> FontFamily.Monospace
        "Cursive" -> FontFamily.Cursive
        else -> systemFontFamilies.computeIfAbsent(familyName) { FontFamily(it) }
    }
