package warlockfe.warlock3.compose.util

/** Opens [url] in the user's browser. It comes from the game server, so anything but a web link is ignored. */
expect fun openUrl(url: String)

internal fun isWebLink(url: String): Boolean = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
