package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.components.StyleChip
import warlockfe.warlock3.compose.components.TextStyleEditor
import warlockfe.warlock3.compose.shim.WarlockFormDialog
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.util.LocalDarkTheme
import warlockfe.warlock3.compose.util.LocalSkin
import warlockfe.warlock3.compose.util.toColorPalette
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.config.NameConfig
import warlockfe.warlock3.core.text.StyleScope
import warlockfe.warlock3.core.text.WarlockColor
import warlockfe.warlock3.core.text.resolve
import warlockfe.warlock3.core.text.resolveRefs
import warlockfe.warlock3.core.text.resolveSourced
import warlockfe.warlock3.core.text.sampleStyle
import kotlin.uuid.Uuid

@Composable
fun NamesView(
    viewModel: NamesViewModel,
    allCharacters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    val names by viewModel.names.collectAsState()
    val characterBase by viewModel.characterBaseStyle.collectAsState()
    val globalBase by viewModel.globalBaseStyle.collectAsState()
    var editingName by remember { mutableStateOf<NameConfig?>(null) }
    val palette = LocalSkin.current.toColorPalette(LocalDarkTheme.current)
    val windowBackground = windowBackgroundOver(listOf(characterBase, globalBase), palette)

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = allCharacters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            names.forEach { name ->
                SettingsListItem(
                    headline = name.text,
                    onEdit = { editingName = name },
                    onDelete = { viewModel.delete(name) },
                    leading = {
                        StyleChip(
                            resolved = resolve(listOf(name.toStyleLayer().resolveRefs(palette))),
                            windowBackground = windowBackground,
                        )
                    },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            SettingsAddButton(
                onClick = {
                    editingName =
                        NameConfig(
                            id = Uuid.random().toString(),
                            text = "",
                            textColor = WarlockColor.Unspecified,
                            backgroundColor = WarlockColor.Unspecified,
                            bold = false,
                            italic = false,
                            underline = false,
                            sound = null,
                        )
                },
                text = "New name",
            )
        }
    }
    editingName?.let { name ->
        EditNameDialog(
            name = name,
            palette = palette,
            windowBackground = windowBackground,
            saveName = { newName ->
                viewModel.save(newName) { editingName = null }
            },
            onClose = { editingName = null },
        )
    }
}

@Composable
private fun EditNameDialog(
    name: NameConfig,
    palette: Map<String, WarlockColor>,
    windowBackground: Color,
    saveName: (NameConfig) -> Unit,
    onClose: () -> Unit,
) {
    val text = rememberTextFieldState(name.text)
    val sound = rememberTextFieldState(name.sound ?: "")
    var styleLayer by remember { mutableStateOf(name.toStyleLayer()) }
    val resolvedLayer = styleLayer.resolveRefs(palette)
    val stack = listOf(StyleScope.CHARACTER to resolvedLayer)
    val startsLowercase = text.text.firstOrNull()?.isLowerCase() == true

    WarlockFormDialog(
        title = "Edit name",
        onDismissRequest = onClose,
        onSubmit = {
            saveName(
                name
                    .withStyle(styleLayer)
                    .copy(
                        text = text.text.toString(),
                        sound = sound.text.toString().ifBlank { null },
                    ),
            )
        },
        desktopSize = DpSize(560.dp, 560.dp),
        submitText = "OK",
    ) {
        WarlockLabeledTextField(
            state = text,
            label = "Name",
            modifier = Modifier.fillMaxWidth(),
            hint = if (startsLowercase) "First letter of name is lowercase" else null,
        )
        TextStyleEditor(
            sourced = resolveSourced(stack),
            sample = sampleStyle(stack),
            editScope = StyleScope.CHARACTER,
            editLayer = resolvedLayer,
            onSave = { styleLayer = it },
            showFont = false,
            palette = palette,
            windowBackground = windowBackground,
        )
        SoundFileField(state = sound, modifier = Modifier.fillMaxWidth())
    }
}
