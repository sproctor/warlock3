package warlockfe.warlock3.compose.util

import com.eygraber.uri.Uri

/** Opens [url] in the user's browser. It comes from the game server, so anything but a web link is ignored. */
expect fun openUrl(url: Uri)

internal fun Uri.isWebLink(): Boolean = scheme?.lowercase() in setOf("http", "https")
