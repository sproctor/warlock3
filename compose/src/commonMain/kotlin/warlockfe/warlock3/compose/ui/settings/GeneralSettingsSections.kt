package warlockfe.warlock3.compose.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import warlockfe.warlock3.core.prefs.ReleaseChannelSetting

// The parts of the General page that only one platform has. The other draws nothing.

/**
 * Picks a Wrayth settings file to import, on mobile, and shows the messages [onImport] hands back.
 * Desktop has this in its menu.
 */
@Composable
internal expect fun WraythImportSection(
    onImport: (path: String, onResult: (List<String>) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
)

/**
 * Picks which releases to be offered as updates, on desktop. The store updates the app on mobile.
 */
@Composable
internal expect fun ReleaseChannelSection(
    selected: ReleaseChannelSetting?,
    onSelect: (ReleaseChannelSetting) -> Unit,
    modifier: Modifier = Modifier,
)
