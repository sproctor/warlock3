package warlockfe.warlock3.wrayth.util

data class WraythStreamWindow(
    val name: String,
    val title: String,
    val subtitle: String?,
    val ifClosed: String?,
    val styleIfClosed: String?,
    val timestamp: Boolean,
    val nameFilterOption: Boolean = false,
    val applyStyling: Boolean = true,
    // The protocol's location attribute, verbatim; where the game suggests the window docks.
    val location: String? = null,
    // `scroll='manual'`: the real client leaves the window where it is as text arrives rather than
    // following the newest line. `auto` and no attribute at all both follow (lab-verified).
    val scrollsManually: Boolean = false,
)
