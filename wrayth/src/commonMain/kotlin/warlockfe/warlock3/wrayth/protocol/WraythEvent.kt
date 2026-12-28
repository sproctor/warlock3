package warlockfe.warlock3.wrayth.protocol

import warlockfe.warlock3.core.client.CreatureStatus
import warlockfe.warlock3.core.client.PanelObject
import warlockfe.warlock3.core.client.RoomMeta
import warlockfe.warlock3.core.compass.Direction
import warlockfe.warlock3.core.text.WarlockStyle
import warlockfe.warlock3.core.window.BackgroundImageHorizontalAlignment
import warlockfe.warlock3.core.window.BackgroundImageMode
import warlockfe.warlock3.core.window.BackgroundImageVerticalAlignment
import warlockfe.warlock3.wrayth.util.CmdDefinition
import warlockfe.warlock3.wrayth.util.WraythCmd
import warlockfe.warlock3.wrayth.util.WraythDialogWindow
import warlockfe.warlock3.wrayth.util.WraythStreamWindow

sealed interface WraythEvent

data class WraythEolEvent(
    val ignoreWhenBlank: Boolean,
) : WraythEvent

data class WraythDataReceivedEvent(
    val text: String,
) : WraythEvent

/**
 * Switches the stream that text goes to; a null [id] returns to main. [needsWindow] marks a switch
 * that only happens if a window for [id] has been declared, as Wrayth does for `<pushStream>`.
 */
data class WraythStreamEvent(
    val id: String?,
    val needsWindow: Boolean = false,
) : WraythEvent

/**
 * `<dynaStream id='...'>` opening ([id] set) or closing ([id] null). Its text belongs to the panel
 * widget (a streamBox) with that id, not to a window's stream.
 */
data class WraythDynaStreamEvent(
    val id: String?,
) : WraythEvent

// `<clearDynaStream id='...'/>`: empties the streamBox with that id.
data class WraythClearDynaStreamEvent(
    val id: String,
) : WraythEvent

data class WraythClearStreamEvent(
    val id: String,
) : WraythEvent

data class WraythModeEvent(
    val id: String?,
) : WraythEvent

data class WraythAppEvent(
    val character: String?,
    val game: String?,
) : WraythEvent

data class WraythOutputEvent(
    val className: String?,
) : WraythEvent

data class WraythStyleEvent(
    val style: WarlockStyle?,
) : WraythEvent

data class WraythPushStyleEvent(
    val style: WarlockStyle,
) : WraythEvent

data object WraythPopStyleEvent : WraythEvent

data class WraythPromptEvent(
    val text: String,
) : WraythEvent

data class WraythTimeEvent(
    val time: Long,
) : WraythEvent

data class WraythRoundTimeEvent(
    val time: String,
) : WraythEvent

data class WraythCastTimeEvent(
    val time: String,
) : WraythEvent

data class WraythSettingsInfoEvent(
    val crc: String?,
    val instance: String?,
) : WraythEvent

data class WraythDialogObjectEvent(
    val data: PanelObject,
) : WraythEvent

data class WraythDialogDataEvent(
    val id: String?,
    val clear: Boolean,
) : WraythEvent

data object WraythCompassEndEvent : WraythEvent

data class WraythDirectionEvent(
    val direction: Direction,
) : WraythEvent

data class WraythLeftEvent(
    val value: String,
) : WraythEvent

data class WraythRightEvent(
    val value: String,
) : WraythEvent

data class WraythSpellEvent(
    val value: String,
) : WraythEvent

data class WraythIndicatorEvent(
    val iconId: String,
    val visible: Boolean,
) : WraythEvent

data class WraythComponentStartEvent(
    val id: String,
) : WraythEvent

data object WraythComponentEndEvent : WraythEvent

data class WraythComponentDefinitionEvent(
    val id: String,
) : WraythEvent

data object WraythHandledEvent : WraythEvent

data class WraythStreamWindowEvent(
    val window: WraythStreamWindow,
) : WraythEvent

data class WraythDialogWindowEvent(
    val window: WraythDialogWindow,
) : WraythEvent

/** The game closing a panel it opened. Only ever carries an id. */
data class WraythCloseDialogEvent(
    val id: String,
) : WraythEvent

/** `<nav rm='…'/>`: the player arrived in a room. [roomId] is null for a room with no id (`<nav/>`). */
data class WraythNavEvent(
    val roomId: String?,
) : WraythEvent

/** `<pulse mana='0|1'/>`: a mana or spirit/stamina pulse just happened. */
data class WraythPulseEvent(
    val manaNext: Boolean,
    val minSeconds: Int,
    val maxSeconds: Int,
) : WraythEvent

data class WraythCreatureStatusEvent(
    val status: CreatureStatus,
) : WraythEvent

data class WraythRoomMetaEvent(
    val roomMeta: RoomMeta,
) : WraythEvent

/**
 * `<objectives action='…'>` opens a batch of `<objective>` tags, each with `<task>`, `<reward>` and
 * `<action>` children, closed by [WraythObjectivesEndEvent]. The client gathers them in between,
 * as it does `<dir>` within `<compass>`.
 */
data class WraythObjectivesStartEvent(
    val action: String?,
) : WraythEvent

data object WraythObjectivesEndEvent : WraythEvent

data class WraythObjectiveEvent(
    val attributes: Map<String, String>,
) : WraythEvent

data class WraythObjectiveChildEvent(
    val name: String,
    val attributes: Map<String, String>,
) : WraythEvent

data class WraythBackgroundEvent(
    val windowName: String,
    val image: String?,
    val mode: BackgroundImageMode,
    val gradientStart: Int,
    val gradientEnd: Int,
    val opacity: Int,
    val horizontalAlignment: BackgroundImageHorizontalAlignment,
    val verticalAlignment: BackgroundImageVerticalAlignment,
) : WraythEvent

data class WraythActionEvent(
    val text: String,
    val command: String,
) : WraythEvent

data class WraythOpenUrlEvent(
    val url: String,
) : WraythEvent

data class WraythParseErrorEvent(
    val text: String,
) : WraythEvent

data class WraythUnhandledTagEvent(
    val tag: String,
    // True the once, for the first sighting of this tag name. The parser is already counting them,
    // and already goes quiet past a few hundred distinct names, so a second tally here would only be
    // a chance to disagree with it.
    val firstSighting: Boolean = false,
) : WraythEvent

/**
 * The server asking for the command list to be refreshed. [listName] is the `default` attribute, which
 * names the list rather than the game - Wrayth files its own cache under a directory of that name.
 */
data class WraythUpdateVerbsEvent(
    val listName: String?,
) : WraythEvent

/**
 * The serial of the command list just sent, arriving right after `</cmdlist>`. Sending it back with the
 * next `_menu update` is how a client says which list it already holds.
 */
data class WraythCmdTimestampEvent(
    val serial: String,
) : WraythEvent

data object WraythStartCmdList : WraythEvent

data object WraythEndCmdList : WraythEvent

data class WraythCliEvent(
    val cmd: CmdDefinition,
) : WraythEvent

data class WraythPushCmdEvent(
    val cmd: WraythCmd,
) : WraythEvent

data class WraythMenuStartEvent(
    val id: Int?,
) : WraythEvent

data object WraythMenuEndEvent : WraythEvent

data class WraythMenuItemEvent(
    val coord: String,
    val noun: String?,
    val category: String?,
) : WraythEvent

data class WraythResourceEvent(
    val picture: String,
) : WraythEvent

/** A `<worldEvent>` notice, which stands for [expiresInMinutes] from when it arrives. */
data class WraythWorldEventEvent(
    val realm: String,
    val message: String,
    val expiresInMinutes: Int,
) : WraythEvent
