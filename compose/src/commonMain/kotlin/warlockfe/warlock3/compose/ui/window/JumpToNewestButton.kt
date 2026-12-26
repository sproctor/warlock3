package warlockfe.warlock3.compose.ui.window

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import warlockfe.warlock3.compose.generated.resources.Res
import warlockfe.warlock3.compose.generated.resources.keyboard_double_arrow_down

private val buttonBackground = Color(0xF02B2B2B)
private val buttonContent = Color(0xFFEDEDED)
private val buttonBorder = Color(0x33FFFFFF)

/**
 * Shown over a window that has been scrolled back while text keeps arriving: takes it to the newest
 * line and has it follow again, as `{BufferBottom}` does. Styled like the find overlay.
 */
@Composable
internal fun JumpToNewestButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(buttonBackground)
                .border(Dp.Hairline, buttonBorder, CircleShape)
                // A click takes focus on desktop, and this button goes away once clicked: the focus
                // would go with it, and with that every key the game view listens for.
                .focusProperties { canFocus = false }
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(Res.drawable.keyboard_double_arrow_down),
            contentDescription = "Jump to newest",
            modifier = Modifier.size(20.dp),
            colorFilter = ColorFilter.tint(buttonContent),
        )
    }
}
