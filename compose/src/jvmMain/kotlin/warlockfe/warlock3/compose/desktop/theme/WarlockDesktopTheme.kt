package warlockfe.warlock3.compose.desktop.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.intui.standalone.theme.IntUiTheme
import org.jetbrains.jewel.intui.standalone.theme.darkThemeDefinition
import org.jetbrains.jewel.intui.standalone.theme.default
import org.jetbrains.jewel.intui.standalone.theme.lightThemeDefinition
import org.jetbrains.jewel.ui.ComponentStyling
import org.jetbrains.jewel.ui.component.styling.LocalScrollbarStyle
import org.jetbrains.jewel.ui.component.styling.ScrollbarStyle
import org.jetbrains.jewel.ui.component.styling.TrackClickBehavior
import org.jetbrains.jewel.ui.theme.scrollbarStyle
import warlockfe.warlock3.compose.util.LocalDarkTheme

@Composable
fun WarlockDesktopTheme(
    isDark: Boolean,
    content: @Composable () -> Unit,
) {
    IntUiTheme(
        theme =
            if (isDark) {
                JewelTheme.darkThemeDefinition()
            } else {
                JewelTheme.lightThemeDefinition()
            },
        // Window and title-bar styling come from Nucleus's Jewel windows, which derive it from the theme.
        styling = ComponentStyling.default(),
    ) {
        CompositionLocalProvider(
            LocalDarkTheme provides isDark,
            LocalScrollbarStyle provides JewelTheme.scrollbarStyle.pagingOnTrackClick(),
        ) {
            WarlockWindowChrome(isDark = isDark, content = content)
        }
    }
}

/**
 * This style, scrolling by a page when the track is clicked, as the scrollbars of the text windows do.
 * Jewel's default, jumping to the spot, puts the top of the thumb there and not its middle, so a click just
 * below the thumb scrolls by almost a page and one just above it hardly at all.
 */
@Composable
private fun ScrollbarStyle.pagingOnTrackClick(): ScrollbarStyle =
    remember(this) {
        ScrollbarStyle(
            colors = colors,
            metrics = metrics,
            trackClickBehavior = TrackClickBehavior.NextPage,
            scrollbarVisibility = scrollbarVisibility,
        )
    }
