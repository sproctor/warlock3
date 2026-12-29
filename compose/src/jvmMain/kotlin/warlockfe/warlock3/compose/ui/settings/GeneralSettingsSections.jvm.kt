package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import warlockfe.warlock3.compose.shim.WarlockHeading
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.core.prefs.ReleaseChannelSetting

@Composable
internal actual fun WraythImportSection(
    onImport: (path: String, onResult: (List<String>) -> Unit) -> Unit,
    modifier: Modifier,
) {
}

@Composable
internal actual fun ReleaseChannelSection(
    selected: ReleaseChannelSetting?,
    onSelect: (ReleaseChannelSetting) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        WarlockHeading("Release channel to check for updates")
        RadioGroup(
            options = ReleaseChannelSetting.entries,
            selected = selected,
            onSelect = onSelect,
            label = { it.label() },
        )
        WarlockText("Changes take effect on next restart.")
    }
}

/**
 * Each channel also picks up everything more stable than itself, so a beta build still moves to the
 * stable release that supersedes it. The labels spell that out - "beta" alone reads like it would
 * strand you on prereleases.
 */
private fun ReleaseChannelSetting.label(): String =
    when (this) {
        ReleaseChannelSetting.CURRENT -> "Current - stay on the channel this build came from"
        ReleaseChannelSetting.STABLE -> "Stable - stable releases only"
        ReleaseChannelSetting.BETA -> "Beta - betas and stable releases"
        ReleaseChannelSetting.ALPHA -> "Alpha - the newest release of any kind"
    }
