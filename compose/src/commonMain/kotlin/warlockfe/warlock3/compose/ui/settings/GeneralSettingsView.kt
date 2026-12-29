package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import warlockfe.warlock3.compose.shim.WarlockButton
import warlockfe.warlock3.compose.shim.WarlockHeading
import warlockfe.warlock3.compose.shim.WarlockLabeledTextField
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockRadioRow
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.shim.WarlockSwitchRow
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.compose.shim.WarlockTextField
import warlockfe.warlock3.compose.util.createPlatformDialogSettings
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.prefs.ThemeSetting
import warlockfe.warlock3.core.prefs.repositories.DEFAULT_MAX_TYPE_AHEAD
import warlockfe.warlock3.core.util.LogSettings
import warlockfe.warlock3.core.util.LogType

/**
 * The General page. Only the type-ahead limit, the script command prefix and the script directories
 * belong to the character picked at the top; the rest are the app's own, whoever is picked.
 */
@Composable
fun GeneralSettingsView(
    viewModel: GeneralSettingsViewModel,
    characters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val currentCharacter by viewModel.currentCharacter.collectAsState()

    SettingsListScaffold(
        selectedCharacter = currentCharacter,
        characters = characters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        WraythImportSection(onImport = viewModel::importWraythFile)
        WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SettingTextField(
                    label = "Maximum lines in scroll back buffer",
                    load = { viewModel.getMaxScrollLines().toString() },
                    save = { viewModel.putMaxScrollLines(it.toIntOrNull()) },
                    keyboardType = KeyboardType.Number,
                    accepts = String::isNotBlank,
                )
                SettingTextField(
                    label = "Minimum command length for history",
                    load = { viewModel.getMinCommandLength().toString() },
                    save = { viewModel.putMinCommandLength(it.toIntOrNull()) },
                    keyboardType = KeyboardType.Number,
                    accepts = String::isNotBlank,
                )

                val markLinks by viewModel.markLinks.collectAsState()
                WarlockSwitchRow(
                    checked = markLinks,
                    onCheckedChange = viewModel::putMarkLinks,
                    text = "Mark links in text",
                )
                val showImages by viewModel.showImages.collectAsState()
                WarlockSwitchRow(
                    checked = showImages,
                    onCheckedChange = viewModel::putShowImages,
                    text = "Show images in stream",
                )
                val suppressPrompts by viewModel.suppressPrompts.collectAsState()
                WarlockSwitchRow(
                    checked = suppressPrompts,
                    onCheckedChange = viewModel::putSuppressPrompts,
                    text = "Hide prompts",
                )
                val autoConnectLastConnection by viewModel.autoConnectLastConnection.collectAsState()
                WarlockSwitchRow(
                    checked = autoConnectLastConnection,
                    onCheckedChange = viewModel::putAutoConnectLastConnection,
                    text = "Reconnect the last connection on startup",
                )

                currentCharacter?.id?.let { characterId ->
                    // Keyed on the character: the fields' text and the effects that load and save it
                    // must start over for each one, or switching straight from one character to
                    // another shows, and saves to, the first.
                    key(characterId) {
                        SettingTextField(
                            label = "Maximum commands to type ahead. 0 to disable buffer",
                            load = { viewModel.getMaxTypeAhead(characterId) ?: DEFAULT_MAX_TYPE_AHEAD.toString() },
                            save = { viewModel.saveMaxTypeAhead(characterId, it) },
                            keyboardType = KeyboardType.Number,
                            error = ::typeAheadError,
                        )
                        SettingTextField(
                            label = "Script command prefix",
                            load = { viewModel.getScriptCommandPrefix(characterId) ?: DEFAULT_SCRIPT_COMMAND_PREFIX },
                            save = { viewModel.saveScriptCommandPrefix(characterId, it) },
                            keyboardType = KeyboardType.Ascii,
                        )
                    }
                }

                val scriptDirs by viewModel.scriptDirs.collectAsState()
                ScriptDirectories(
                    defaultDir = viewModel.defaultScriptDir,
                    dirs = scriptDirs,
                    onAdd = viewModel::addScriptDir,
                    onDelete = viewModel::deleteScriptDir,
                )

                val currentTheme by viewModel.theme.collectAsState()
                Column(Modifier.fillMaxWidth()) {
                    WarlockHeading("Select theme")
                    RadioGroup(
                        options = ThemeSetting.entries,
                        selected = currentTheme,
                        onSelect = viewModel::putTheme,
                        label = { it.name },
                    )
                }

                val releaseChannel by viewModel.releaseChannel.collectAsState()
                ReleaseChannelSection(selected = releaseChannel, onSelect = viewModel::putReleaseChannel)

                val currentSkin by viewModel.skinFile.collectAsState()
                SkinFile(currentSkin, onPick = viewModel::putSkinFile)

                val logSettings by viewModel.logSettings.collectAsState()
                logSettings?.let { settings ->
                    Logging(
                        settings = settings,
                        onPickPath = viewModel::putLoggingPath,
                        onPickType = viewModel::putLoggingType,
                        onTimestampsChange = viewModel::putLoggingTimestamps,
                    )
                }
            }
        }
    }
}

/**
 * A field that shows the stored value of a setting, from [load], and saves each edit as it is made.
 * An edit is only saved when it [accepts] the text and there is no [error] to show for it.
 */
@Composable
private fun SettingTextField(
    label: String,
    load: suspend () -> String,
    save: suspend (String) -> Unit,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier,
    accepts: (String) -> Boolean = { true },
    error: (String) -> String? = { null },
) {
    val state = rememberTextFieldState()
    var shownError by remember { mutableStateOf<String?>(null) }
    val currentLoad by rememberUpdatedState(load)
    val currentSave by rememberUpdatedState(save)
    val currentAccepts by rememberUpdatedState(accepts)
    val currentError by rememberUpdatedState(error)
    LaunchedEffect(state) {
        syncSettingText(
            state = state,
            load = { currentLoad() },
            save = { currentSave(it) },
            accepts = { text ->
                shownError = currentError(text)
                shownError == null && currentAccepts(text)
            },
        )
    }
    WarlockLabeledTextField(
        state = state,
        label = label,
        modifier = modifier.fillMaxWidth(),
        error = shownError,
        keyboardType = keyboardType,
    )
}

@Composable
private fun ScriptDirectories(
    defaultDir: String,
    dirs: List<String>,
    onAdd: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val launcher =
        rememberDirectoryPickerLauncher(
            dialogSettings = FileKitDialogSettings.createPlatformDialogSettings("Choose a script directory"),
        ) { directory ->
            if (directory != null) {
                onAdd(directory.absolutePath())
            }
        }
    Column(modifier.fillMaxWidth()) {
        WarlockHeading("Script directories")
        SettingsListItem(headline = defaultDir, onEdit = null, onDelete = null)
        dirs.forEach { dir ->
            SettingsListItem(
                headline = dir,
                onEdit = null,
                onDelete = { onDelete(dir) },
            )
        }
        WarlockButton(onClick = { launcher.launch() }, text = "Add a directory")
    }
}

@Composable
private fun SkinFile(
    path: String?,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val launcher =
        rememberFilePickerLauncher(
            dialogSettings = FileKitDialogSettings.createPlatformDialogSettings("Choose a skin file"),
            directory = path?.let { PlatformFile(it) },
        ) { file ->
            if (file != null) {
                onPick(file.absolutePath())
            }
        }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WarlockHeading("Select skin")
        ReadOnlyField(path ?: "Default")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WarlockOutlinedButton(
                onClick = { onPick(null) },
                text = "Use default skin",
                enabled = path != null,
            )
            WarlockButton(onClick = { launcher.launch() }, text = "Change skin")
        }
    }
}

@Composable
private fun Logging(
    settings: LogSettings,
    onPickPath: (String) -> Unit,
    onPickType: (LogType) -> Unit,
    onTimestampsChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val launcher =
        rememberDirectoryPickerLauncher(
            dialogSettings = FileKitDialogSettings.createPlatformDialogSettings("Choose a base logging directory"),
            directory = PlatformFile(settings.basePath),
        ) { directory ->
            if (directory != null) {
                onPickPath(directory.absolutePath())
            }
        }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        WarlockHeading("Logging settings")
        ReadOnlyField(settings.basePath)
        WarlockButton(onClick = { launcher.launch() }, text = "Change directory")
        Spacer(Modifier.height(4.dp))
        WarlockText("Select logging style")
        RadioGroup(
            options = LogType.entries,
            selected = settings.type,
            onSelect = onPickType,
            label = { it.name },
        )
        WarlockSwitchRow(
            checked = settings.logTimestamps,
            onCheckedChange = onTimestampsChange,
            text = "Add timestamps to logs",
        )
    }
}

/** Shows [text], which is set some other way than typing it, so that all of a long one can be read. */
@Composable
private fun ReadOnlyField(
    text: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberTextFieldState(text)
    LaunchedEffect(text) {
        state.setTextAndPlaceCursorAtEnd(text)
    }
    WarlockTextField(state = state, modifier = modifier.fillMaxWidth(), readOnly = true)
}

@Composable
internal fun <T> RadioGroup(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup()) {
        options.forEach { option ->
            WarlockRadioRow(
                selected = option == selected,
                onClick = { onSelect(option) },
                text = label(option),
            )
        }
    }
}

private const val DEFAULT_SCRIPT_COMMAND_PREFIX = "."

private fun typeAheadError(text: String): String? {
    val value = text.toIntOrNull()
    return when {
        value == null -> "Invalid number"
        value < 0 -> "Must be non-negative"
        else -> null
    }
}
