package warlockfe.warlock3.compose.shim

import androidx.compose.runtime.Composable
import org.jetbrains.jewel.ui.component.Text

@Suppress("ktlint:compose:modifier-missing-check")
@Composable
actual fun WarlockConfirmationDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    WarlockAlertDialog(
        title = title,
        text = text,
        onDismissRequest = onDismiss,
        confirmButton = {
            WarlockButton(
                text = "Confirm",
                onClick = onConfirm,
            )
        },
        dismissButton = {
            WarlockOutlinedButton(
                text = "Cancel",
                onClick = onDismiss,
            )
        },
    )
}
