package warlockfe.warlock3.compose.shim

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import warlockfe.warlock3.compose.components.DropdownSelect
import warlockfe.warlock3.compose.components.RadioRow
import warlockfe.warlock3.compose.components.ScrollableColumn
import warlockfe.warlock3.compose.components.SwitchRow

actual val warlockContentColor: Color
    @Composable get() = LocalContentColor.current

actual val disclosureArrowSize: Dp = 20.dp

@Composable
actual fun WarlockBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = enabled,
        onBackCompleted = onBack,
    )
}

@Composable
actual fun WarlockText(
    text: String,
    modifier: Modifier,
    color: Color,
) {
    Text(text, modifier = modifier, color = color)
}

@Composable
actual fun WarlockHeading(
    text: String,
    modifier: Modifier,
) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.titleMedium)
}

@Composable
actual fun WarlockSecondaryText(
    text: String,
    modifier: Modifier,
) {
    Text(
        text,
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
actual fun WarlockButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
    enabled: Boolean,
) {
    Button(onClick = onClick, modifier = modifier, enabled = enabled) {
        Text(text)
    }
}

@Composable
actual fun WarlockOutlinedButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
    enabled: Boolean,
) {
    OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled) {
        Text(text)
    }
}

@Composable
actual fun WarlockCheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
    modifier: Modifier,
) {
    Row(
        modifier =
            modifier.toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Checkbox,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(16.dp))
        Text(text)
    }
}

@Composable
actual fun WarlockSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
    modifier: Modifier,
) {
    SwitchRow(checked = checked, onCheckedChange = onCheckedChange, text = text, modifier = modifier)
}

@Composable
actual fun WarlockRadioRow(
    selected: Boolean,
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
) {
    RadioRow(selected = selected, onClick = onClick, text = text, modifier = modifier)
}

@Composable
actual fun <T> WarlockDropdownSelect(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier,
    itemLabelBuilder: (T) -> String,
    textStyle: TextStyle?,
) {
    DropdownSelect(
        items = items,
        selected = selected,
        onSelect = onSelect,
        modifier = modifier,
        itemLabelBuilder = itemLabelBuilder,
        textStyle = textStyle,
    )
}

@Composable
actual fun WarlockTextField(
    state: TextFieldState,
    modifier: Modifier,
    enabled: Boolean,
    readOnly: Boolean,
    onSubmit: (() -> Unit)?,
    placeholder: String?,
) {
    TextField(
        state = state,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        keyboardOptions = if (onSubmit != null) KeyboardOptions(imeAction = ImeAction.Done) else KeyboardOptions.Default,
        onKeyboardAction =
            onSubmit?.let { submit ->
                KeyboardActionHandler { performDefaultAction ->
                    submit()
                    // Done's own action, which closes the soft keyboard.
                    performDefaultAction()
                }
            },
        label = placeholder?.let { @Composable { Text(it) } },
        lineLimits = TextFieldLineLimits.SingleLine,
    )
}

@Composable
actual fun WarlockLabeledTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
    error: String?,
    hint: String?,
    keyboardType: KeyboardType,
) {
    TextField(
        state = state,
        modifier = modifier,
        label = { Text(label) },
        isError = error != null,
        supportingText = (error ?: hint)?.let { @Composable { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        lineLimits = TextFieldLineLimits.SingleLine,
    )
}

@Composable
actual fun WarlockLabeledPasswordField(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
) {
    var revealed by remember { mutableStateOf(false) }
    // One field for both states: it keeps focus across the toggle, and keeps the password keyboard,
    // which neither autocorrects what is typed nor learns it.
    SecureTextField(
        state = state,
        modifier = modifier,
        label = { Text(label) },
        trailingIcon = {
            TextButton(onClick = { revealed = !revealed }) {
                Text(if (revealed) "Hide" else "Show")
            }
        },
        textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.System,
    )
}

@Composable
actual fun ColumnScope.WarlockFormTextArea(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
) {
    TextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 10),
    )
}

@Composable
actual fun WarlockChoiceItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    ListItem(onClick = onClick, modifier = modifier) {
        Text(text)
    }
}

@Composable
actual fun WarlockHorizontalDivider(modifier: Modifier) {
    HorizontalDivider(modifier = modifier)
}

@Composable
actual fun WarlockSurface(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Surface(modifier = modifier, content = content)
}

@Composable
actual fun WarlockScrollableColumn(
    modifier: Modifier,
    state: ScrollState,
    contentPadding: PaddingValues,
    verticalArrangement: Arrangement.Vertical,
    horizontalAlignment: Alignment.Horizontal,
    content: @Composable ColumnScope.() -> Unit,
) {
    ScrollableColumn(
        modifier = modifier,
        state = state,
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        contentPadding = contentPadding,
        content = content,
    )
}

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
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title) },
        text = {
            // AlertDialog caps the height of its text but doesn't scroll it.
            WarlockScrollableColumn {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = submitEnabled) {
                Text(submitText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        },
    )
}

@Suppress("ktlint:compose:modifier-missing-check")
@Composable
actual fun WarlockConfirmationDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Confirm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
