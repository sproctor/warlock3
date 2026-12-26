package warlockfe.warlock3.compose.ui.sge

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.shim.WarlockChoiceItem
import warlockfe.warlock3.compose.shim.WarlockHorizontalDivider
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn

/** A step of the SGE connect wizard that picks one of [choices]: the game, or the character. */
@Composable
fun <T> SgeChoiceView(
    choices: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onBackPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        SgeChoiceList(
            choices = choices,
            label = label,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            WarlockOutlinedButton(
                modifier = Modifier.padding(16.dp),
                onClick = onBackPress,
                text = "Back",
            )
        }
    }
}

/** A scrolling list of [choices], separated by dividers, that picks one with a click. */
@Composable
internal fun <T> SgeChoiceList(
    choices: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    WarlockScrollableColumn(modifier = modifier.fillMaxWidth()) {
        choices.forEachIndexed { index, choice ->
            WarlockChoiceItem(text = label(choice), onClick = { onSelect(choice) })
            if (index < choices.lastIndex) {
                WarlockHorizontalDivider()
            }
        }
    }
}
