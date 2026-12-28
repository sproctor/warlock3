package warlockfe.warlock3.app

// java.awt.Desktop would start the AWT toolkit, which a Tao app never loads, so hand the URL to
// the platform's own opener instead.
internal fun openUrl(url: String) {
    val os = System.getProperty("os.name").lowercase()
    val command =
        when {
            os.contains("mac") -> listOf("open", url)
            os.contains("win") -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
            else -> listOf("xdg-open", url)
        }
    try {
        ProcessBuilder(command).inheritIO().start()
    } catch (_: Exception) {
        // Silently ignore problems
    }
}
