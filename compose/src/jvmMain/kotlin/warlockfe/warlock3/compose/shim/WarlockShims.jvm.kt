package warlockfe.warlock3.compose.shim

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.foundation.theme.LocalContentColor
import org.jetbrains.jewel.ui.Orientation
import org.jetbrains.jewel.ui.component.CheckboxRow
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Divider
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.RadioButtonRow
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.component.TextArea
import org.jetbrains.jewel.ui.component.TextField

actual val warlockContentColor: Color
    @Composable get() = LocalContentColor.current

actual val disclosureArrowSize: Dp = 16.dp

@Composable
actual fun WarlockBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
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
    Text(text, modifier = modifier)
}

@Composable
actual fun WarlockSecondaryText(
    text: String,
    modifier: Modifier,
) {
    Text(text, modifier = modifier, color = LocalContentColor.current.copy(alpha = 0.6f))
}

@Composable
actual fun WarlockButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
    enabled: Boolean,
) {
    DefaultButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    ) {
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
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    ) {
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
    CheckboxRow(checked = checked, onCheckedChange = onCheckedChange, text = text, modifier = modifier)
}

@Composable
actual fun WarlockSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
    modifier: Modifier,
) {
    WarlockCheckboxRow(checked = checked, onCheckedChange = onCheckedChange, text = text, modifier = modifier)
}

@Composable
actual fun WarlockRadioRow(
    selected: Boolean,
    onClick: () -> Unit,
    text: String,
    modifier: Modifier,
) {
    RadioButtonRow(selected = selected, onClick = onClick, text = text, modifier = modifier)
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
        onKeyboardAction = onSubmit?.let { submit -> KeyboardActionHandler { submit() } },
        placeholder = placeholder?.let { @Composable { Text(it) } },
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
    LabeledField(label, modifier) {
        WarlockTextField(state = state, modifier = Modifier.fillMaxWidth())
        (error ?: hint)?.let { Text(it) }
    }
}

@Composable
actual fun WarlockLabeledPasswordField(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
) {
    LabeledField(label, modifier) {
        WarlockPasswordField(state = state, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
actual fun ColumnScope.WarlockFormTextArea(
    state: TextFieldState,
    label: String,
    modifier: Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label)
        TextArea(state = state, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun LabeledField(
    label: String,
    modifier: Modifier = Modifier,
    field: @Composable () -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label)
        field()
    }
}

@Composable
actual fun WarlockChoiceItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Text(
        text = text,
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(12.dp),
    )
}

@Composable
actual fun WarlockHorizontalDivider(modifier: Modifier) {
    Divider(orientation = Orientation.Horizontal, modifier = modifier.fillMaxWidth())
}

@Composable
actual fun WarlockSurface(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.background(JewelTheme.globalColors.panelBackground)) {
        content()
    }
}
