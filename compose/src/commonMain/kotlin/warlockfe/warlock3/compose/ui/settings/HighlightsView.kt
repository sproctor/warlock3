package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import sh.calvin.reorderable.ReorderableColumn
import warlockfe.warlock3.compose.components.StyleChip
import warlockfe.warlock3.compose.components.TextStyleEditor
import warlockfe.warlock3.compose.generated.resources.Res
import warlockfe.warlock3.compose.generated.resources.drag_indicator
import warlockfe.warlock3.compose.shim.WarlockCheckboxRow
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockRadioRow
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.compose.shim.warlockContentColor
import warlockfe.warlock3.compose.util.LocalDarkTheme
import warlockfe.warlock3.compose.util.LocalSkin
import warlockfe.warlock3.compose.util.regexErrorMessage
import warlockfe.warlock3.compose.util.regexGroupCount
import warlockfe.warlock3.compose.util.toColorPalette
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.models.Highlight
import warlockfe.warlock3.core.text.StyleLayer
import warlockfe.warlock3.core.text.StyleScope
import warlockfe.warlock3.core.text.WarlockColor
import warlockfe.warlock3.core.text.resolve
import warlockfe.warlock3.core.text.resolveRefs
import warlockfe.warlock3.core.text.resolveSourced
import warlockfe.warlock3.core.text.sampleStyle
import kotlin.uuid.Uuid

@Composable
fun HighlightsView(
    viewModel: HighlightsViewModel,
    allCharacters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    val highlights by viewModel.highlights.collectAsState()
    val characterBase by viewModel.characterBaseStyle.collectAsState()
    val globalBase by viewModel.globalBaseStyle.collectAsState()
    var editingHighlight by remember { mutableStateOf<Highlight?>(null) }
    val palette = LocalSkin.current.toColorPalette(LocalDarkTheme.current)
    val windowBackground = windowBackgroundOver(listOf(characterBase, globalBase), palette)

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = allCharacters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            ReorderableColumn(
                list = highlights,
                onSettle = { from, to -> viewModel.move(from, to) },
                modifier = Modifier.fillMaxWidth(),
            ) { _, highlight, _ ->
                key(highlight.id) {
                    ReorderableItem(modifier = Modifier.fillMaxWidth()) {
                        SettingsListItem(
                            headline = highlight.pattern,
                            onEdit = { editingHighlight = highlight },
                            onDelete = { viewModel.delete(highlight) },
                            leading = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Image(
                                        painter = painterResource(Res.drawable.drag_indicator),
                                        contentDescription = "Drag to reorder",
                                        modifier = Modifier.size(24.dp).draggableHandle(),
                                        colorFilter = ColorFilter.tint(warlockContentColor),
                                    )
                                    StyleChip(
                                        resolved = resolve(listOf((highlight.styles[0] ?: StyleLayer()).resolveRefs(palette))),
                                        windowBackground = windowBackground,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SettingsAddButton(
                onClick = {
                    editingHighlight =
                        Highlight(
                            id = Uuid.random(),
                            pattern = "",
                            styles = emptyMap(),
                            isRegex = false,
                            ignoreCase = true,
                            matchPartialWord = true,
                            sound = null,
                        )
                },
                text = "Add highlight",
            )
        }
    }
    editingHighlight?.let { highlight ->
        EditHighlightDialog(
            highlight = highlight,
            palette = palette,
            windowBackground = windowBackground,
            saveHighlight = { newHighlight ->
                viewModel.save(newHighlight) { editingHighlight = null }
            },
            onClose = { editingHighlight = null },
        )
    }
}

@Composable
private fun EditHighlightDialog(
    highlight: Highlight,
    palette: Map<String, WarlockColor>,
    windowBackground: Color,
    saveHighlight: (Highlight) -> Unit,
    onClose: () -> Unit,
) {
    val pattern = rememberTextFieldState(highlight.pattern)
    // The style of the whole match, then of each capture group.
    val styles =
        remember { mutableStateListOf<StyleLayer>().apply { addAll(highlight.styles.values) } }
    var isRegex by remember { mutableStateOf(highlight.isRegex) }
    var matchPartialWord by remember { mutableStateOf(highlight.matchPartialWord) }
    var ignoreCase by remember { mutableStateOf(highlight.ignoreCase) }
    val sound = rememberTextFieldState(highlight.sound ?: "")

    val patternText = pattern.text.toString()
    val patternError = if (isRegex) regexErrorMessage(patternText) else null
    val groupCount = if (isRegex) regexGroupCount(patternText) else 1

    // Every group gets a style. The list only grows, so a group that goes away while the pattern is
    // being typed still has its style when it comes back.
    LaunchedEffect(groupCount) {
        while (styles.size <= groupCount) {
            styles.add(StyleLayer())
        }
    }

    WarlockFormDialog(
        title = "Edit Highlight",
        onDismissRequest = onClose,
        onSubmit = {
            saveHighlight(
                Highlight(
                    id = highlight.id,
                    pattern = pattern.text.toString(),
                    styles = styles.withIndex().associate { (index, style) -> index to style },
                    isRegex = isRegex,
                    matchPartialWord = matchPartialWord,
                    ignoreCase = ignoreCase,
                    sound = sound.text.toString().ifBlank { null },
                ),
            )
        },
        desktopSize = DpSize(700.dp, 650.dp),
    ) {
        Row(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            WarlockRadioRow(
                selected = !isRegex,
                onClick = { isRegex = false },
                text = "Text highlight",
            )
            WarlockRadioRow(
                selected = isRegex,
                onClick = { isRegex = true },
                text = "Regex highlight",
            )
        }
        WarlockLabeledTextField(
            state = pattern,
            label = "Pattern",
            modifier = Modifier.fillMaxWidth(),
            error = patternError?.let { "Error: $it" },
        )
        // The effect above adds a new group's style on the next frame.
        for (i in 0 until minOf(groupCount, styles.size)) {
            val layer = styles[i].resolveRefs(palette)
            val stack = listOf(StyleScope.CHARACTER to layer)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isRegex) {
                    WarlockText("Group $i")
                }
                TextStyleEditor(
                    sourced = resolveSourced(stack),
                    sample = sampleStyle(stack),
                    editScope = StyleScope.CHARACTER,
                    editLayer = layer,
                    onSave = { styles[i] = it },
                    showFont = false,
                    showMonospace = true,
                    palette = palette,
                    windowBackground = windowBackground,
                )
            }
        }
        if (!isRegex) {
            styles.firstOrNull()?.let { style ->
                WarlockCheckboxRow(
                    checked = style.entireLine == true,
                    onCheckedChange = { styles[0] = style.copy(entireLine = it) },
                    text = "Highlight entire line",
                )
            }
            WarlockCheckboxRow(
                checked = matchPartialWord,
                onCheckedChange = { matchPartialWord = it },
                text = "Match partial words",
            )
        }
        WarlockCheckboxRow(
            checked = ignoreCase,
            onCheckedChange = { ignoreCase = it },
            text = "Ignore case",
        )
        SoundFileField(state = sound, modifier = Modifier.fillMaxWidth())
    }
}
