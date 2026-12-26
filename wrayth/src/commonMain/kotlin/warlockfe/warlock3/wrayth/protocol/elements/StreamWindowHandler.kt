package warlockfe.warlock3.wrayth.protocol.elements

import warlockfe.warlock3.wrayth.protocol.BaseElementListener
import warlockfe.warlock3.wrayth.protocol.StartElement
import warlockfe.warlock3.wrayth.protocol.WraythEvent
import warlockfe.warlock3.wrayth.protocol.WraythStreamWindowEvent
import warlockfe.warlock3.wrayth.util.WraythStreamWindow

class StreamWindowHandler : BaseElementListener() {
    override fun startElement(element: StartElement): WraythEvent? {
        val id = element.attributes["id"] ?: return null
        // ifClosed defaults to "main" and is set to null if it was blank
        // Consumers should
        return WraythStreamWindowEvent(
            WraythStreamWindow(
                name = id,
                title = element.attributes["title"] ?: id,
                subtitle = element.attributes["subtitle"],
                ifClosed = (element.attributes["ifClosed"] ?: "main").takeIf { it.isNotBlank() },
                styleIfClosed = element.attributes["styleIfClosed"],
                nameFilterOption = element.attributes["nameFilterOption"].toBoolean(),
                timestamp = element.attributes["timestamp"].equals("on", ignoreCase = true),
                // The saved layout wins over this; it only seeds where the window first docks.
                location = element.attributes["location"],
                scrollsManually = element.attributes["scroll"] == "manual",
            ),
        )
    }
}
