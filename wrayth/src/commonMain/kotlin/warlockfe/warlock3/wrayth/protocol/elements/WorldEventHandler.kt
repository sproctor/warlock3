package warlockfe.warlock3.wrayth.protocol.elements

import warlockfe.warlock3.wrayth.protocol.BaseElementListener
import warlockfe.warlock3.wrayth.protocol.WraythEvent
import warlockfe.warlock3.wrayth.protocol.WraythHandledEvent
import warlockfe.warlock3.wrayth.protocol.WraythWorldEventEvent

/**
 * `<worldEvent realm expires time>message</worldEvent>`, a GemStone notice. The message is never part
 * of the text around it, and a notice with no message or no time left to run is ignored, both as in
 * Saga.
 */
class WorldEventHandler : BaseElementListener() {
    // Claims the text, which the protocol handler then gathers for endElement.
    override fun characters(data: String): WraythEvent = WraythHandledEvent

    override fun endElement(
        attributes: Map<String, String>,
        text: String,
    ): WraythEvent? {
        val message = text.trim().ifEmpty { return null }
        val minutes = attributes["expires"]?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        return WraythWorldEventEvent(
            realm = attributes["realm"].orEmpty(),
            message = message,
            expiresInMinutes = minutes,
        )
    }
}
