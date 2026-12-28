package warlockfe.warlock3.compose.util

/**
 * Whether [url] may be opened for the game server. The platforms' openers launch anything they are
 * given, so nothing but http and https gets through.
 */
internal fun isWebLink(url: String): Boolean = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
