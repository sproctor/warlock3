package warlockfe.warlock3.compose.util

import android.content.ActivityNotFoundException
import android.content.Intent
import com.eygraber.uri.Uri
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.context

actual fun openUrl(url: Uri) {
    if (!url.isWebLink()) return
    val intent =
        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url.toString()))
            // Required to start an activity from the application context
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        FileKit.context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No browser installed
    } catch (_: SecurityException) {
        // The app that handles the link won't let us start it
    }
}
