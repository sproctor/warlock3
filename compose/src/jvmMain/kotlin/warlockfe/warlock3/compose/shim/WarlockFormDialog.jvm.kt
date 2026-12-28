package warlockfe.warlock3.compose.shim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

@Suppress("ktlint:compose:modifier-missing-check")
@Composable
actual fun WarlockFormDialog(
    title: String,
    onDismissRequest: () -> Unit,
    onSubmit: () -> Unit,
    desktopSize: DpSize,
    submitText: String,
    submitEnabled: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    WarlockDialog(
        title = title,
        onCloseRequest = onDismissRequest,
        width = desktopSize.width,
        height = desktopSize.height,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Takes the leftover height, so the buttons stay at the bottom whatever the fields need.
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val viewportHeight = maxHeight
                WarlockScrollableColumn(modifier = Modifier.fillMaxSize()) {
                    // At least as tall as what shows, so a field can take the height the others leave.
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = viewportHeight),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                WarlockOutlinedButton(onClick = onDismissRequest, text = "Cancel")
                WarlockButton(onClick = onSubmit, text = submitText, enabled = submitEnabled)
            }
        }
    }
}
