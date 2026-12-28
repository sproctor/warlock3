package warlockfe.warlock3.compose.util

import platform.Foundation.NSURL
import platform.UIKit.UIApplication

internal fun openUrl(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    UIApplication.sharedApplication.openURL(nsUrl)
}
