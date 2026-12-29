package warlockfe.warlock3.compose.shim

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

// The controls a shared screen is built from. Each platform draws them in its own design system:
// Jewel on desktop, Material 3 on mobile. A screen that is the same on both apart from which
// library draws its controls belongs in commonMain, built from these.

/** The color text and icons draw in when given none: the platform theme's current content color. */
@get:Composable
expect val warlockContentColor: Color

/**
 * The side of the arrow that expands a collapsible row. The row's content is indented by this plus
 * the gap after the arrow, so it lines up under the row's label.
 */
expect val disclosureArrowSize: Dp

/**
 * While [enabled], the system's back button or gesture calls [onBack], ahead of the back handling of
 * any screen around this one. Desktop has no system back, so there it does nothing.
 */
@Composable
expect fun WarlockBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
)

/** A line of text in the platform's body style. [color] defaults to the current content color. */
@Composable
expect fun WarlockText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
)

/** The heading of a section within a page. */
@Composable
expect fun WarlockHeading(
    text: String,
    modifier: Modifier = Modifier,
)

/** De-emphasized text: a hint or note beside a control, drawn dimmer than [WarlockText]. */
@Composable
expect fun WarlockSecondaryText(
    text: String,
    modifier: Modifier = Modifier,
)

/** The primary button of a form or dialog. */
@Composable
expect fun WarlockButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
)

/** A secondary button: everything that is not the one primary action. */
@Composable
expect fun WarlockOutlinedButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
)

/** A checkbox with its label; clicking either toggles it. */
@Composable
expect fun WarlockCheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
    modifier: Modifier = Modifier,
)

/**
 * A setting that is on or off and takes effect at once, with its label; clicking either toggles it.
 * A switch on mobile, where a [WarlockCheckboxRow] is for a choice that is submitted with a form. A
 * checkbox on desktop.
 */
@Composable
expect fun WarlockSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    text: String,
    modifier: Modifier = Modifier,
)

/** One option of a group, with its label; clicking either picks it. */
@Composable
expect fun WarlockRadioRow(
    selected: Boolean,
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
)

/**
 * A read-only dropdown of [items], showing [selected] as [dropdownSelectedIndex] picks it: nothing
 * for a null that is not one of the items, the first item for a value no longer in the list.
 * [textStyle] replaces the platform's default style for the labels.
 */
@Composable
expect fun <T> WarlockDropdownSelect(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemLabelBuilder: (T) -> String = { it.toString() },
    textStyle: TextStyle? = null,
)

/**
 * A single-line text field. [onSubmit], when given, runs on Enter (or the keyboard's Done key).
 * [placeholder] names the field: desktop shows it while the field is empty, mobile as the field's
 * label.
 */
@Composable
expect fun WarlockTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    onSubmit: (() -> Unit)? = null,
    placeholder: String? = null,
)

/**
 * A [WarlockTextField] for a form, with [label] naming it whether or not it is empty. [error] says
 * what is wrong with its text, or is null when nothing is. [hint] is a remark on text that is fine,
 * shown when there is no error. [keyboardType] picks the soft keyboard it opens.
 */
@Composable
expect fun WarlockLabeledTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    keyboardType: KeyboardType = KeyboardType.Unspecified,
)

/**
 * A [WarlockLabeledTextField] that masks what is typed, with a Show/Hide button so the user can
 * check it.
 */
@Composable
expect fun WarlockLabeledPasswordField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
)

/**
 * A labeled field for text of many lines, in a [WarlockFormDialog]. On desktop it takes the height
 * the form's other fields leave, so it grows with the window; on mobile it grows with its text, up
 * to a limit.
 */
@Composable
expect fun ColumnScope.WarlockFormTextArea(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
)

/** A full-width row of a list that picks one thing: clicking anywhere on it runs [onClick]. */
@Composable
expect fun WarlockChoiceItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
)

/** A full-width line between two rows. */
@Composable
expect fun WarlockHorizontalDivider(modifier: Modifier = Modifier)

/** The background of a whole screen, in the platform theme's color. */
@Composable
expect fun WarlockSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
)

/** A column that scrolls vertically, with the platform's scrollbar. */
@Composable
expect fun WarlockScrollableColumn(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
)

/**
 * A dialog holding a form: its fields, laid out in a column that scrolls, over a Cancel button and one that
 * submits it. [desktopSize] is the size its window opens at on desktop; on mobile it fits its content.
 */
@Composable
expect fun WarlockFormDialog(
    title: String,
    onDismissRequest: () -> Unit,
    onSubmit: () -> Unit,
    desktopSize: DpSize,
    submitText: String = "Save",
    submitEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
)

/** Asks the user to confirm something that can't be undone, with a Cancel and a Confirm button. */
@Composable
expect fun WarlockConfirmationDialog(
    title: String,
    text: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
)
