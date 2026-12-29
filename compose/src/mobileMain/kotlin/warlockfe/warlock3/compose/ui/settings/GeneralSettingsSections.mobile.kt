package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import warlockfe.warlock3.compose.components.ScrollableColumn
import warlockfe.warlock3.compose.shim.WarlockButton
import warlockfe.warlock3.compose.util.createPlatformDialogSettings
import warlockfe.warlock3.core.prefs.ReleaseChannelSetting

@Composable
internal actual fun WraythImportSection(
    onImport: (path: String, onResult: (List<String>) -> Unit) -> Unit,
    modifier: Modifier,
) {
    var resultMessages by remember { mutableStateOf(emptyList<String>()) }
    val launcher =
        rememberFilePickerLauncher(
            dialogSettings = FileKitDialogSettings.createPlatformDialogSettings("Choose Wrayth settings file to import"),
        ) { file ->
            if (file != null) {
                onImport(file.absolutePath()) { messages ->
                    resultMessages = messages
                }
            }
        }
    WarlockButton(
        onClick = { launcher.launch() },
        text = "Import settings from Wrayth settings file",
        modifier = modifier.padding(bottom = 16.dp),
    )
    if (resultMessages.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { resultMessages = emptyList() },
            confirmButton = {
                TextButton(onClick = { resultMessages = emptyList() }) {
                    Text("OK")
                }
            },
            text = {
                SelectionContainer {
                    ScrollableColumn {
                        resultMessages.forEach { message ->
                            Text(message)
                        }
                    }
                }
            },
        )
    }
}

@Composable
internal actual fun ReleaseChannelSection(
    selected: ReleaseChannelSetting?,
    onSelect: (ReleaseChannelSetting) -> Unit,
    modifier: Modifier,
) {
}
