package warlockfe.warlock3.wrayth.network

import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import com.eygraber.uri.Uri
import kotlinx.collections.immutable.mutate
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toPersistentHashSet
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import warlockfe.warlock3.core.client.ClientCloseWindowEvent
import warlockfe.warlock3.core.client.ClientCompassEvent
import warlockfe.warlock3.core.client.ClientEvent
import warlockfe.warlock3.core.client.ClientNavEvent
import warlockfe.warlock3.core.client.ClientOpenUrlEvent
import warlockfe.warlock3.core.client.ClientOpenWindowEvent
import warlockfe.warlock3.core.client.ClientPromptEvent
import warlockfe.warlock3.core.client.ClientTextEvent
import warlockfe.warlock3.core.client.ClientWindowInfoEvent
import warlockfe.warlock3.core.client.CreatureStatus
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.client.Objective
import warlockfe.warlock3.core.client.PanelObject
import warlockfe.warlock3.core.client.PulseInfo
import warlockfe.warlock3.core.client.RoomMeta
import warlockfe.warlock3.core.client.SendCommandType
import warlockfe.warlock3.core.client.StreamLineFeed
import warlockfe.warlock3.core.client.WarlockAction
import warlockfe.warlock3.core.client.WarlockClient
import warlockfe.warlock3.core.client.WarlockMenuData
import warlockfe.warlock3.core.client.WarlockMenuItem
import warlockfe.warlock3.core.client.WarlockProxy
import warlockfe.warlock3.core.client.WarlockSocket
import warlockfe.warlock3.core.compass.Direction
import warlockfe.warlock3.core.prefs.repositories.CharacterRepository
import warlockfe.warlock3.core.prefs.repositories.DEFAULT_MAX_TYPE_AHEAD
import warlockfe.warlock3.core.prefs.repositories.LoggingRepository
import warlockfe.warlock3.core.text.StyledString
import warlockfe.warlock3.core.text.StyledStringVariable
import warlockfe.warlock3.core.text.WarlockStyle
import warlockfe.warlock3.core.text.isBlank
import warlockfe.warlock3.core.util.getIgnoringCase
import warlockfe.warlock3.core.util.replaceOrAdd
import warlockfe.warlock3.core.window.ClientBackgroundImage
import warlockfe.warlock3.core.window.TextStream
import warlockfe.warlock3.core.window.WindowInfo
import warlockfe.warlock3.core.window.WindowLocation
import warlockfe.warlock3.core.window.WindowRegistry
import warlockfe.warlock3.core.window.WindowType
import warlockfe.warlock3.wrayth.protocol.WraythActionEvent
import warlockfe.warlock3.wrayth.protocol.WraythAppEvent
import warlockfe.warlock3.wrayth.protocol.WraythBackgroundEvent
import warlockfe.warlock3.wrayth.protocol.WraythCastTimeEvent
import warlockfe.warlock3.wrayth.protocol.WraythClearDynaStreamEvent
import warlockfe.warlock3.wrayth.protocol.WraythClearStreamEvent
import warlockfe.warlock3.wrayth.protocol.WraythCliEvent
import warlockfe.warlock3.wrayth.protocol.WraythCloseDialogEvent
import warlockfe.warlock3.wrayth.protocol.WraythCmdTimestampEvent
import warlockfe.warlock3.wrayth.protocol.WraythCompassEndEvent
import warlockfe.warlock3.wrayth.protocol.WraythComponentDefinitionEvent
import warlockfe.warlock3.wrayth.protocol.WraythComponentEndEvent
import warlockfe.warlock3.wrayth.protocol.WraythComponentStartEvent
import warlockfe.warlock3.wrayth.protocol.WraythCreatureStatusEvent
import warlockfe.warlock3.wrayth.protocol.WraythDataReceivedEvent
import warlockfe.warlock3.wrayth.protocol.WraythDialogDataEvent
import warlockfe.warlock3.wrayth.protocol.WraythDialogObjectEvent
import warlockfe.warlock3.wrayth.protocol.WraythDialogWindowEvent
import warlockfe.warlock3.wrayth.protocol.WraythDirectionEvent
import warlockfe.warlock3.wrayth.protocol.WraythDynaStreamEvent
import warlockfe.warlock3.wrayth.protocol.WraythEndCmdList
import warlockfe.warlock3.wrayth.protocol.WraythEolEvent
import warlockfe.warlock3.wrayth.protocol.WraythEvent
import warlockfe.warlock3.wrayth.protocol.WraythHandledEvent
import warlockfe.warlock3.wrayth.protocol.WraythIndicatorEvent
import warlockfe.warlock3.wrayth.protocol.WraythLeftEvent
import warlockfe.warlock3.wrayth.protocol.WraythMenuEndEvent
import warlockfe.warlock3.wrayth.protocol.WraythMenuItemEvent
import warlockfe.warlock3.wrayth.protocol.WraythMenuStartEvent
import warlockfe.warlock3.wrayth.protocol.WraythModeEvent
import warlockfe.warlock3.wrayth.protocol.WraythNavEvent
import warlockfe.warlock3.wrayth.protocol.WraythObjectiveChildEvent
import warlockfe.warlock3.wrayth.protocol.WraythObjectiveEvent
import warlockfe.warlock3.wrayth.protocol.WraythObjectivesEndEvent
import warlockfe.warlock3.wrayth.protocol.WraythObjectivesStartEvent
import warlockfe.warlock3.wrayth.protocol.WraythOpenUrlEvent
import warlockfe.warlock3.wrayth.protocol.WraythOutputEvent
import warlockfe.warlock3.wrayth.protocol.WraythParseErrorEvent
import warlockfe.warlock3.wrayth.protocol.WraythPopStyleEvent
import warlockfe.warlock3.wrayth.protocol.WraythPromptEvent
import warlockfe.warlock3.wrayth.protocol.WraythProtocolHandler
import warlockfe.warlock3.wrayth.protocol.WraythPulseEvent
import warlockfe.warlock3.wrayth.protocol.WraythPushCmdEvent
import warlockfe.warlock3.wrayth.protocol.WraythPushStyleEvent
import warlockfe.warlock3.wrayth.protocol.WraythResourceEvent
import warlockfe.warlock3.wrayth.protocol.WraythRightEvent
import warlockfe.warlock3.wrayth.protocol.WraythRoomMetaEvent
import warlockfe.warlock3.wrayth.protocol.WraythRoundTimeEvent
import warlockfe.warlock3.wrayth.protocol.WraythSettingsInfoEvent
import warlockfe.warlock3.wrayth.protocol.WraythSpellEvent
import warlockfe.warlock3.wrayth.protocol.WraythStartCmdList
import warlockfe.warlock3.wrayth.protocol.WraythStreamEvent
import warlockfe.warlock3.wrayth.protocol.WraythStreamWindowEvent
import warlockfe.warlock3.wrayth.protocol.WraythStyleEvent
import warlockfe.warlock3.wrayth.protocol.WraythTimeEvent
import warlockfe.warlock3.wrayth.protocol.WraythUnhandledTagEvent
import warlockfe.warlock3.wrayth.protocol.WraythUpdateVerbsEvent
import warlockfe.warlock3.wrayth.protocol.WraythWorldEventEvent
import warlockfe.warlock3.wrayth.util.CmdDefinition
import warlockfe.warlock3.wrayth.util.CommandListStore
import warlockfe.warlock3.wrayth.util.ObjectiveBuilder
import warlockfe.warlock3.wrayth.util.TIMERS_WINDOW
import warlockfe.warlock3.wrayth.util.WraythCmd
import warlockfe.warlock3.wrayth.util.WraythStreamWindow
import warlockfe.warlock3.wrayth.util.applyObjectives
import warlockfe.warlock3.wrayth.util.pulseTimerObjects
import warlockfe.warlock3.wrayth.util.resolve
import kotlin.math.max
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

private val baseUri = Uri.parse("https://www.play.net/")

/** The game's own name for its World Events window. */
private const val WORLD_EVENTS_WINDOW = "worldEvents"

class WraythClient(
    private val characterRepository: CharacterRepository,
    private val windowRegistry: WindowRegistry,
    private val fileLogging: LoggingRepository,
    private val ioDispatcher: CoroutineDispatcher,
    private val socket: WarlockSocket,
    private val commandListStore: CommandListStore?,
    // The lines of the streams scripts are watching; the parse loop skips the rest. Given by a
    // test, to count what is sent.
    private val streamLineFeed: StreamLineFeed = StreamLineFeed(),
    // The time of day world events expire by. Given by a test, whose time is virtual.
    private val clock: Clock = Clock.System,
) : WarlockClient {
    private val writeContext = ioDispatcher.limitedParallelism(1)

    private val logger = Logger.withTag("WraythClient")

    private val newLinePattern = Regex("\r?\n")

    private val scope = CoroutineScope(ioDispatcher)

    // Settings
    private var maxTypeAhead: Int = DEFAULT_MAX_TYPE_AHEAD

    private var proxy: WarlockProxy? = null

    private var gameCode: String? = null

    // A buffer (vs the default rendezvous) so the parse loop can run ahead of a momentarily-busy
    // subscriber (notably the UI-thread GameViewModel collector during a recomposition burst) instead
    // of blocking on it per text event. No replay; SUSPEND overflow keeps every event (scripts rely on
    // seeing them all) once the buffer fills.
    private val _eventFlow = MutableSharedFlow<ClientEvent>(extraBufferCapacity = 256)
    override val eventFlow: SharedFlow<ClientEvent> = _eventFlow.asSharedFlow()

    override fun streamLines(stream: String): Flow<ClientTextEvent> = streamLineFeed.linesOf(stream)

    private val _characterId = MutableStateFlow<String?>(null)
    override val characterId: StateFlow<String?> = _characterId.asStateFlow()

    private val _roundTimeEnd = MutableStateFlow<Long?>(null)
    override val roundTimeEnd = _roundTimeEnd.asStateFlow()

    private val _castTimeEnd = MutableStateFlow<Long?>(null)
    override val castTimeEnd = _castTimeEnd.asStateFlow()

    private val _gameName = MutableStateFlow<String?>(null)
    override val gameName = _gameName.asStateFlow()

    private val _characterName = MutableStateFlow<String?>(null)
    override val characterName = _characterName.asStateFlow()

    private val _leftHand = MutableStateFlow<String?>(null)
    override val leftHand = _leftHand.asStateFlow()

    private val _rightHand = MutableStateFlow<String?>(null)
    override val rightHand = _rightHand.asStateFlow()

    private val _spellHand = MutableStateFlow<String?>(null)
    override val spellHand = _spellHand.asStateFlow()

    private val _indicators = MutableStateFlow<Set<String>>(emptySet())
    override val indicators = _indicators.asStateFlow()

    private val _roomId = MutableStateFlow<String?>(null)
    override val roomId = _roomId.asStateFlow()

    private val _roomMeta = MutableStateFlow<RoomMeta?>(null)
    override val roomMeta = _roomMeta.asStateFlow()

    private val _creatures = MutableStateFlow<Map<String, CreatureStatus>>(emptyMap())
    override val creatures = _creatures.asStateFlow()

    private val _lastPulse = MutableStateFlow<PulseInfo?>(null)
    override val lastPulse = _lastPulse.asStateFlow()

    private var timersWindowOpened = false

    // How many world events have been shown, to name each one's line.
    private var worldEventCount = 0

    private val _objectives = MutableStateFlow<List<Objective>>(emptyList())
    override val objectives = _objectives.asStateFlow()

    // The <objectives> batch being gathered, between its start and end tags
    private var objectivesAction: String? = null
    private var objectivesBatch: MutableList<ObjectiveBuilder>? = null

    private val componentsMutex = Mutex()
    private var components = persistentMapOf<String, StyledString>()

    private val logMutex = Mutex()
    private val logBuffer = mutableListOf<suspend () -> Unit>()
    private var logName: String? = null

    private val windows = mutableMapOf<String, WraythStreamWindow>()

    // Streams the game pushed to without declaring a window for them, already reported.
    private val undeclaredStreams = mutableSetOf<String>()

    private val _windowInfo = MutableStateFlow<List<WindowInfo>>(emptyList())
    override val windowInfo = _windowInfo.asStateFlow()

    private val commandQueue = Channel<String>(Channel.UNLIMITED)
    private val currentTypeAhead = MutableStateFlow(0)

    private var menuCount = 0

    // Line state variables
    private var isPrompting = false
    private val lineBuffer = LineBuffer()

    private val cliCache = mutableListOf<CmdDefinition>()

    private var cliCoords = persistentMapOf<String, CmdDefinition>()

    // The list `<updateverbs>` named, and the serial of the copy we hold, for `_menu update`.
    private var verbListName: String? = null
    private var commandListSerial: String? = null

    private val _menuData = MutableStateFlow(WarlockMenuData(0, emptyList()))
    override val menuData: StateFlow<WarlockMenuData> = _menuData.asStateFlow()
    private var currentCmd: WraythCmd? = null

    private var currentMenuId: Int = 0

    private val cachedMenuItems = mutableListOf<WarlockMenuItem>()

    // Starts off, as Wrayth's does: the protocol is not on until a <mode> tag turns it on. A server
    // sends <mode id="GAME"/> before anything else, so the raw reader below hands straight over.
    private var parseText = false

    // Read from the socket but not consumed yet: what a read in raw mode took past the <mode> tag
    // that ended it. Both branches of the read loop drain this before reading any more.
    private var pendingText = ""

    private var currentStream: TextStream? = null

    // Every streamBox a panel holds, by id, with the panel it sits in, so the dynaStream that fills
    // it later can find it. Where the dynaStream being read is going, while one is open.
    private val streamBoxes = mutableMapOf<String, StreamBoxSlot>()
    private var openDynaStream: DynaStreamTarget? = null

    private var currentStyle: WarlockStyle? = null
    private val styleStack = ArrayDeque<WarlockStyle>()

    // Whether the current `<output>` block is monospace ("mono"). Line-level; applies to echoed text too.
    private var monospace: Boolean = false

    private var dialogDataId: String? = null
    private val directions: HashSet<Direction> = hashSetOf()

    private val _disconnected = MutableStateFlow(false)
    override val disconnected = _disconnected.asStateFlow()

    private var delta: Duration = 0.seconds

    override fun getCurrentTime() = Clock.System.now() + delta

    init {
        scope.launch {
            commandQueue.consumeEach { command ->
                if (maxTypeAhead > 0) {
                    currentTypeAhead.first { it < maxTypeAhead }
                }
                currentTypeAhead.update { it + 1 }
                sendCommandDirect(command)
            }
        }
        characterId
            .onEach {
                if (it != null) {
                    windowRegistry.setCharacterId(it)
                }
            }.launchIn(scope)
    }

    override suspend fun connect(key: String) {
        // The client's own windows are announced here rather than on construction, so the game
        // screen, which subscribes to eventFlow before it connects us, hears about them.
        listOf(
            WraythStreamWindow(
                name = "warlockscripts",
                title = "Running scripts",
                subtitle = null,
                ifClosed = null,
                styleIfClosed = null,
                timestamp = false,
                applyStyling = false,
            ),
            WraythStreamWindow(
                name = "scriptoutput",
                title = "Script output",
                subtitle = null,
                ifClosed = "main",
                styleIfClosed = "echo",
                timestamp = false,
                applyStyling = false,
            ),
            WraythStreamWindow(
                name = "debug",
                title = "Debug",
                subtitle = null,
                ifClosed = null,
                styleIfClosed = null,
                timestamp = false,
                applyStyling = false,
            ),
        ).forEach { addWindow(it) }
        announceTimersWindow()
        scope.launch { keepTimersCurrent() }
        scope.launch {
            socket.write(key + "\n")
            logger.d { "Sent key" }
            socket.write("/FE:WRAYTH /VERSION:1.0.1.28 /P:SAGA /XML\n")
            logger.d { "Sent FE info" }

            val protocolHandler = WraythProtocolHandler()

            while (!socket.isClosed) {
                try {
                    if (parseText) {
                        // This is the standard wrayth parser
                        val line: String?
                        if (pendingText.contains('\n')) {
                            // Whole lines the handover left behind, taken one at a time.
                            line = pendingText.substringBefore('\n').removeSuffix("\r")
                            pendingText = pendingText.substringAfter('\n')
                        } else {
                            // What is left of it is half a line, since a raw read stops on
                            // whatever bytes had arrived rather than on a newline. The socket
                            // has the rest.
                            val rest = socket.readLine()
                            line = rest?.let { pendingText + it }
                            pendingText = ""
                        }
                        if (line == null) {
                            // Connection closed by server
                            disconnected()
                            break
                        }
                        logComplete { line }
                        debug(line)
                        val events = protocolHandler.parseLine(line)
                        events.forEach { handleEvent(it) }
                    } else {
                        // This is the strange mode to read books and create characters
                        // A mode tag can hand back partway through the buffer, and what is left
                        // of it is raw text again - ahead of anything still on the socket.
                        val text =
                            if (pendingText.isNotEmpty()) {
                                pendingText.also { pendingText = "" }
                            } else {
                                socket.readAvailable()
                            }
                        if (text == null) {
                            // Connection closed by server
                            disconnected()
                            break
                        }
                        // check for <mode> tag
                        val modeStart = text.indexOf("<mode")
                        if (modeStart >= 0) {
                            rawPrint(text.substring(0, modeStart))
                            parseText = true
                            // Everything from the tag on is protocol. Buffer it for the branch
                            // above rather than parsing it here: it may hold several lines, and
                            // the read can stop mid-line, in which case the next one finishes it.
                            pendingText = text.substring(modeStart)
                        } else {
                            rawPrint(text)
                        }
                    }
                } catch (e: IOException) {
                    logger.d(e) { "IO exception: " + e.message }
                    disconnected()
                    break
                }
            }
        }
    }

    private suspend fun handleEvent(event: WraythEvent) {
        when (event) {
            WraythHandledEvent -> {}

            is WraythModeEvent -> {
                if (event.id.equals("cmgr", true)) {
                    parseText = false
                }
            }

            is WraythStreamEvent -> {
                lineBuffer.discardComponent()
                flushBuffer(true)
                val id = event.id ?: "main"
                if (event.needsWindow && id != "main" && id !in windows) {
                    // Wrayth reports this back to the server as an error and leaves the text where
                    // it was, so it shows, and scripts match it, as if the push had not been sent.
                    // Said once per stream, since a game that does it will do it on every line.
                    if (undeclaredStreams.add(id)) {
                        getMainStream().appendLine(
                            StyledString(
                                "The game sent text to a window it never declared (\"$id\"); showing it here instead",
                                WarlockStyle.Error,
                            ),
                        )
                    }
                } else {
                    currentStream = getStream(id)
                }
            }

            is WraythClearStreamEvent -> {
                getStream(event.id).clear()
            }

            is WraythDataReceivedEvent -> {
                bufferText(StyledString(event.text))
            }

            is WraythEolEvent -> {
                // We're working under the assumption that an end tag is always on the same line as the start tag
                flushBuffer(event.ignoreWhenBlank)
            }

            is WraythAppEvent -> {
                val game = event.game
                val character = event.character
                if (game != null && character != null) {
                    val characterId = "${event.game}:${event.character}".lowercase()
                    _characterId.value = characterId
                    logMutex.withLock {
                        logName = "${event.game}_${event.character}"
                        logBuffer.forEach { it() }
                        logBuffer.clear()
                    }
                    if (characterRepository.getCharacter(characterId) == null) {
                        characterRepository.saveCharacter(
                            GameCharacter(
                                id = characterId,
                                gameCode = game,
                                name = character,
                            ),
                        )
                    }
                    _gameName.value = game
                    _characterName.value = character
                }
            }

            is WraythOutputEvent -> {
                monospace = event.className?.equals("mono", true) ?: false
            }

            is WraythStyleEvent -> {
                currentStyle = event.style
            }

            is WraythPushStyleEvent -> {
                styleStack.addLast(event.style)
            }

            WraythPopStyleEvent -> {
                styleStack.removeLastOrNull()
            }

            is WraythPromptEvent -> {
                currentTypeAhead.update { max(0, it - 1) }
                styleStack.clear()
                lineBuffer.discardComponent()
                currentStyle = null
                currentStream = null
                if (!isPrompting) {
                    getMainStream().appendPartial(
                        StyledString(event.text).let { if (monospace) it.applyMonospace() else it },
                        isPrompt = true,
                    )
                    isPrompting = true
                }
                notifyListeners(ClientPromptEvent)
            }

            is WraythTimeEvent -> {
                val newTime = Instant.fromEpochSeconds(event.time)
                val now = Clock.System.now()
                val adjustedTime = now + delta
                if (event.time > adjustedTime.epochSeconds) {
                    // We're in the previous second
                    delta = newTime - now
                } else if (event.time < adjustedTime.epochSeconds) {
                    // We're in the next second
                    delta = newTime + 1.seconds - now
                }
            }

            is WraythRoundTimeEvent -> {
                event.time.toLongOrNull()?.let {
                    _roundTimeEnd.value = it
                }
            }

            is WraythCastTimeEvent -> {
                event.time.toLongOrNull()?.let {
                    _castTimeEnd.value = it
                }
            }

            is WraythIndicatorEvent -> {
                if (event.visible) {
                    _indicators.update { it + event.iconId }
                } else {
                    _indicators.update { it - event.iconId }
                }
            }

            is WraythSettingsInfoEvent -> {
                gameCode = event.instance
                // The game with a pulse to time. The window is there from the start, so it is in
                // place before the first pulse comes, up to a minute or so in.
                if (event.instance?.startsWith("GS") == true) {
                    openTimersWindow()
                    announceWorldEventsWindow()
                }

                // We don't actually handle server settings

                // The connection hangs until an empty command is sent, matches Wrayth
                sendCommandDirect("")
            }

            is WraythDialogDataEvent -> {
                if (event.id == null) {
                    dialogDataId?.let { windowRegistry.getOrCreatePanel(it).updateState() }
                }
                dialogDataId = event.id
                if (event.clear && event.id != null) {
                    this@WraythClient.windowRegistry.getOrCreatePanel(event.id).clear()
                    streamBoxes.values.removeAll { it.panelId == event.id }
                }
            }

            is WraythDialogObjectEvent -> {
                dialogDataId?.let {
                    val data = event.data
                    if (data is PanelObject.StreamBox) streamBoxes[data.id] = StreamBoxSlot(panelId = it, box = data)
                    windowRegistry.getOrCreatePanel(it).setObject(data)
                }
            }

            is WraythDynaStreamEvent -> {
                val id = event.id
                if (id != null) {
                    if (id in streamBoxes) {
                        // The text around it is still one line, so it is set aside rather than flushed.
                        lineBuffer.openDiversion()
                        openDynaStream = DynaStreamTarget.Box(id)
                    } else {
                        // No panel holds a box by that name: a stream window does, as dynaStream was
                        // read before streamBoxes were.
                        handleEvent(WraythStreamEvent(id))
                        openDynaStream = DynaStreamTarget.Stream
                    }
                } else {
                    when (val open = openDynaStream) {
                        is DynaStreamTarget.Box -> {
                            val text = lineBuffer.closeDiversion()
                            val slot = streamBoxes[open.id]
                            if (slot != null && text != null && text.toText().isNotEmpty()) {
                                val previous = slot.box.text
                                updateStreamBox(slot, if (previous == null) text else previous + StyledString("\n") + text)
                            }
                        }

                        DynaStreamTarget.Stream -> {
                            handleEvent(WraythStreamEvent(null))
                        }

                        // A closing tag with nothing open, such as the end of a dynaStream with no id.
                        null -> {}
                    }
                    openDynaStream = null
                }
            }

            is WraythClearDynaStreamEvent -> {
                streamBoxes[event.id]?.let { updateStreamBox(it, null) }
            }

            is WraythCompassEndEvent -> {
                notifyListeners(ClientCompassEvent(directions.toPersistentHashSet()))
                directions.clear()
            }

            is WraythDirectionEvent -> {
                directions += event.direction
            }

            is WraythLeftEvent -> {
                _leftHand.value = event.value
            }

            is WraythRightEvent -> {
                _rightHand.value = event.value
            }

            is WraythSpellEvent -> {
                _spellHand.value = event.value
            }

            is WraythComponentDefinitionEvent -> {
                // bufferText styles this the way it styles the text either side of it on the line,
                // and content substituted in later renders with that.
                bufferText(
                    text =
                        StyledString(
                            persistentListOf(
                                StyledStringVariable(
                                    name = event.id,
                                    styles = persistentListOf(),
                                ),
                            ),
                        ),
                )
                lineBuffer.openComponent(event.id)
            }

            is WraythComponentStartEvent -> {
                lineBuffer.openComponent(event.id)
            }

            WraythComponentEndEvent -> {
                val closed = lineBuffer.closeComponent()
                if (closed != null) {
                    val (id, value) = closed
                    // Either replace the component in the map with the new value
                    //  or remove the component from the map (if we got an empty one)
                    componentsMutex.withLock {
                        components =
                            if (value.substrings.isEmpty()) {
                                components.removing(id)
                            } else {
                                components.putting(id, value)
                            }
                    }
                    windowRegistry.updateComponent(id, value)
                } else {
                    // mismatched component tags?
                }
            }

            is WraythNavEvent -> {
                _roomId.value = event.roomId
                // Room meta stays: the game sends <roommeta> ahead of <nav> (at login, at least),
                // and the next room's replaces it. Saga keeps it the same way.
                _creatures.value = emptyMap()
                notifyListeners(ClientNavEvent)
            }

            is WraythPulseEvent -> {
                _lastPulse.value =
                    PulseInfo(
                        time = getCurrentTime(),
                        manaNext = event.manaNext,
                        minSeconds = event.minSeconds,
                        maxSeconds = event.maxSeconds,
                    )
                openTimersWindow()
            }

            is WraythWorldEventEvent -> {
                showWorldEvent(event)
            }

            is WraythCreatureStatusEvent -> {
                _creatures.update { it + (event.status.exist to event.status) }
            }

            is WraythRoomMetaEvent -> {
                // As Saga does: one sent inside another stream (a remote view of some other
                // room) isn't about this room.
                if (currentStream.isMainStream) {
                    _roomMeta.value = event.roomMeta
                }
            }

            is WraythObjectivesStartEvent -> {
                objectivesAction = event.action
                objectivesBatch = mutableListOf()
            }

            is WraythObjectiveEvent -> {
                objectivesBatch?.add(ObjectiveBuilder(event.attributes))
            }

            is WraythObjectiveChildEvent -> {
                objectivesBatch?.lastOrNull()?.addChild(event.name, event.attributes)
            }

            WraythObjectivesEndEvent -> {
                objectivesBatch?.let { batch ->
                    _objectives.update { applyObjectives(it, objectivesAction, batch.map { builder -> builder.build() }) }
                }
                objectivesBatch = null
                objectivesAction = null
            }

            is WraythBackgroundEvent -> {
                handleBackground(event)
            }

            is WraythStreamWindowEvent -> {
                addWindow(event.window)
            }

            is WraythDialogWindowEvent -> {
                // Every panel the game opens is registered, resident or not, so it has a title and a
                // type to render with. Resident is what decides whether it may be saved, not whether
                // we know about it. An openDialog for a panel that is already up is the game updating
                // its contents, which the nested dialogData has already done by now.
                val window = event.window
                lateinit var info: WindowInfo
                _windowInfo.update { windowInfo ->
                    val existing = windowInfo.firstOrNull { it.name == window.id }
                    info =
                        WindowInfo(
                            name = window.id,
                            title = window.title,
                            subtitle = null,
                            windowType = WindowType.PANEL,
                            showTimestamps = false,
                            backgroundImage = existing?.backgroundImage,
                            resident = window.resident,
                            location = WindowLocation.fromProtocol(window.location),
                            requestedWidth = window.width,
                            requestedHeight = window.height,
                        )
                    windowInfo.replaceOrAdd(info) { it.name == info.name }
                }
                notifyListeners(ClientWindowInfoEvent(info))
                // The vitals and command bars are chrome we draw ourselves, so a panel bound for
                // one is registered above but never opened as a window in the layout.
                if (!info.location.isChrome) {
                    notifyListeners(ClientOpenWindowEvent(name = window.id))
                }
            }

            is WraythCloseDialogEvent -> {
                streamBoxes.values.removeAll { it.panelId == event.id }
                notifyListeners(ClientCloseWindowEvent(name = event.id))
            }

            is WraythActionEvent -> {
                bufferText(
                    StyledString(
                        text = event.text,
                        style = WarlockStyle.Link(WarlockAction.SendCommand(event.command)),
                    ),
                )
            }

            is WraythOpenUrlEvent -> {
                try {
                    val url = resolve(baseUri, Uri.parse(event.url))
                    notifyListeners(ClientOpenUrlEvent(url))
                } catch (_: Exception) {
                    // Silently ignore exceptions
                }
            }

            is WraythUpdateVerbsEvent -> {
                // Load before asking, so a server that answers "nothing new" leaves us with a full
                // set of commands rather than none. Without a cached list the serial is 1, which is
                // what the real client sends when it has only the list that shipped with it.
                val listName = event.listName
                verbListName = listName
                // Only on the way in: this tag arrives more than once a session, and by the second
                // time the list is already in hand and the file has nothing newer to say.
                val cached = if (commandListSerial == null) listName?.let { commandListStore?.load(it) } else null
                if (cached != null) {
                    commandListSerial = cached.serial
                    cliCoords =
                        cliCoords.mutate { map ->
                            cached.commands.forEach { map[it.coord] = it }
                        }
                }
                sendCommandDirect("_menu update ${commandListSerial ?: "1"}")
            }

            is WraythCmdTimestampEvent -> {
                // Arrives just after `</cmdlist>`, so the entries it names are already merged in.
                commandListSerial = event.serial
                verbListName?.let { commandListStore?.save(it, event.serial, cliCoords.values) }
            }

            is WraythStartCmdList -> {
                // ignore for now
            }

            is WraythEndCmdList -> {
                cliCoords =
                    cliCoords.mutate { map ->
                        cliCache.forEach { cli ->
                            map[cli.coord] = cli
                        }
                    }
                cliCache.clear()
            }

            is WraythCliEvent -> {
                cliCache.add(event.cmd)
            }

            is WraythPushCmdEvent -> {
                handlePushCmd(event)
            }

            is WraythMenuStartEvent -> {
                event.id?.let {
                    currentMenuId = it
                }
            }

            is WraythMenuItemEvent -> {
                handleMenuItem(event)
            }

            is WraythMenuEndEvent -> {
                _menuData.update { menu ->
                    if (menu.id != currentMenuId) {
                        menu
                    } else {
                        menu.copy(items = cachedMenuItems.toPersistentList())
                    }
                }
                cachedMenuItems.clear()
            }

            is WraythUnhandledTagEvent -> {
                // Once per tag name, and only when debug output is on: a tag we do not handle is
                // usually harmless, but it is the first thing to look for when something the game
                // sent did not show up, and it is invisible from inside the game otherwise.
                if (event.firstSighting && logger.config.minSeverity <= Severity.Debug) {
                    getMainStream().appendLine(
                        StyledString(
                            "unhandled tag: <${event.tag}>",
                            WarlockStyle.Error,
                        ),
                    )
                }
            }

            is WraythParseErrorEvent -> {
                getMainStream().appendLine(
                    StyledString(
                        "parse error: ${event.text}",
                        WarlockStyle.Error,
                    ),
                )
            }

            is WraythResourceEvent -> {
                flushBuffer(true)
                gameCode?.filter { it.isLetter() }?.lowercase()?.let { code ->
                    val url = "https://www.play.net/bfe/$code-art/${event.picture}.jpg"
                    logger.d { "Got resource: $url" }
                    (currentStream ?: getMainStream()).appendResource(url)
                    if (currentStream.isMainStream) {
                        isPrompting = false
                    }
                }
            }
        }
    }

    private suspend fun handleBackground(event: WraythBackgroundEvent) {
        var updatedWindow: WindowInfo? = null
        _windowInfo.update { currentWindowInfo ->
            val index = currentWindowInfo.indexOfFirst { it.name == event.windowName }
            if (index != -1) {
                val window = currentWindowInfo[index]
                val backgroundImage =
                    if (event.image != null) {
                        ClientBackgroundImage(
                            image = resolveBackgroundImage(event.image),
                            mode = event.mode,
                            gradientStart = event.gradientStart,
                            gradientEnd = event.gradientEnd,
                            opacity = event.opacity,
                            horizontalAlignment = event.horizontalAlignment,
                            verticalAlignment = event.verticalAlignment,
                        )
                    } else {
                        null
                    }
                updatedWindow =
                    window.copy(
                        backgroundImage = backgroundImage,
                    )
                val updatedInfo = currentWindowInfo.toMutableList()
                updatedInfo[index] = updatedWindow
                updatedInfo
            } else {
                currentWindowInfo
            }
        }
        updatedWindow?.let { notifyListeners(ClientWindowInfoEvent(it)) }
    }

    private fun handlePushCmd(event: WraythPushCmdEvent) {
        val cmd = event.cmd
        if (cmd.coord != null) {
            val action =
                WarlockAction.SendCommandWithLookup {
                    val cmdDef = cliCoords[cmd.coord]
                    if (cmdDef != null) {
                        replaceTemplateSymbols(
                            text = cmdDef.command,
                            cmdNoun = cmd.noun,
                            cmdId = cmd.exist,
                            eventNoun = null,
                        )
                    } else {
                        print(
                            StyledString(
                                "Could not find cli for coord: ${cmd.coord}",
                                WarlockStyle.Error,
                            ),
                        )
                        ""
                    }
                }
            styleStack.addLast(
                WarlockStyle.Link(action),
            )
        } else if (cmd.exist != null) {
            styleStack.addLast(
                WarlockStyle.Link(
                    WarlockAction.OpenMenu { requestMenu(cmd) },
                ),
            )
        } else {
            styleStack.addLast(WarlockStyle(""))
        }
    }

    private fun handleMenuItem(event: WraythMenuItemEvent) {
        cliCoords[event.coord]?.let { command ->
            val cmd = currentCmd
            if (cmd != null) {
                cachedMenuItems.add(
                    WarlockMenuItem(
                        label =
                            replaceTemplateSymbols(
                                text = command.menu,
                                cmdNoun = cmd.noun,
                                cmdId = cmd.exist,
                                eventNoun = event.noun,
                            ),
                        category = command.category,
                        action = {
                            sendCommand(
                                replaceTemplateSymbols(
                                    text = command.command,
                                    cmdNoun = cmd.noun,
                                    cmdId = cmd.exist,
                                    eventNoun = event.noun,
                                ),
                            )
                        },
                    ),
                )
            }
        }
    }

    private suspend fun updateStreamBox(
        slot: StreamBoxSlot,
        text: StyledString?,
    ) {
        val box = slot.box.copy(text = text)
        streamBoxes[box.id] = slot.copy(box = box)
        val panel = windowRegistry.getOrCreatePanel(slot.panelId)
        panel.setObject(box)
        panel.updateState()
    }

    private fun bufferText(text: StyledString) {
        var styledText = text
        currentStyle?.let { styledText = styledText.applyStyle(it) }
        styleStack.forEach { styledText = styledText.applyStyle(it) }
        if (monospace) styledText = styledText.applyMonospace()
        lineBuffer.append(styledText)
    }

    private suspend fun appendToStream(
        styledText: StyledString,
        stream: TextStream,
        ignoreWhenBlank: Boolean,
    ) {
        val reachedMain = doAppendToStream(styledText, stream, ignoreWhenBlank)
        val publish = streamLineFeed.isWatched(stream.id)
        // Most lines are in streams nobody is collecting: nothing more to do for them.
        if (!reachedMain && !publish) return
        val text = styledText.toText()
        if (text.isNotBlank()) {
            val event = ClientTextEvent(text, stream.id)
            if (publish) streamLineFeed.send(event)
            if (reachedMain) {
                logSimple { text }
                notifyListeners(event)
            }
        }
    }

    /** Appends the line to [stream], and to the stream it falls back to; true if main got it. */
    private suspend fun doAppendToStream(
        styledText: StyledString,
        stream: TextStream,
        ignoreWhenBlank: Boolean,
    ): Boolean {
        if (ignoreWhenBlank && styledText.isBlank()) {
            return false
        }
        stream.appendLine(styledText, ignoreWhenBlank)
        if (stream.isMainStream) {
            isPrompting = false
            return true
        } else {
            // send text to `ifClosed` stream, if stream isn't main
            windows[stream.id]?.ifClosed?.let { ifClosed ->
                val ifClosedStream = getStream(ifClosed)
                if (ifClosedStream.isMainStream) {
                    isPrompting = false
                }
                val style = windows[stream.id]?.styleIfClosed
                ifClosedStream.appendLine(
                    text = style?.let { styledText.applyStyle(WarlockStyle(it)) } ?: styledText,
                    ignoreWhenBlank = ignoreWhenBlank,
                    showWhenClosed = stream.id,
                )
                return ifClosedStream.isMainStream
            }
            return false
        }
    }

    private suspend fun flushBuffer(ignoreWhenBlank: Boolean) {
        // Null while a component is still open: its content is not the line's, and the line is not
        // finished until the component that interrupted it closes.
        val styledText = lineBuffer.takeLine() ?: return
        appendToStream(styledText, currentStream ?: getMainStream(), ignoreWhenBlank)
    }

    override suspend fun sendCommand(line: String): SendCommandType =
        withContext(NonCancellable) {
            printCommand(line)
            commandQueue.send(line)
            SendCommandType.COMMAND
        }

    override suspend fun sendWidgetCommand(
        command: String,
        echo: String?,
    ) {
        // Wrayth semantics: the widget's cmd goes to the server as-is (it is often an internal form
        // like "_ready weapon") and only the echo attribute, when present, is shown to the user.
        echo?.let { printCommand(it) }
        sendCommandDirect(command)
    }

    override fun requestMenu(
        exist: String,
        noun: String?,
    ): Int = requestMenu(WraythCmd(coord = null, noun = noun, exist = exist))

    private fun requestMenu(cmd: WraythCmd): Int {
        val menuId = menuCount++
        _menuData.value = WarlockMenuData(menuId, emptyList())
        currentCmd = cmd
        scope.launch {
            sendCommandDirect("_menu #${cmd.exist} $menuId")
        }
        return menuId
    }

    override suspend fun sendCommandDirect(command: String) {
        withContext(writeContext) {
            try {
                logger.d { "Writing command: $command" }
                socket.write("<c>$command\n")

                logSimple { ">$command" }
                logComplete { "<command>$command</command>" }
            } catch (e: IOException) {
                print(StyledString("Could not send command: ${e.message}", WarlockStyle.Error))
            }
        }
    }

    override fun disconnect() {
        doDisconnect()
        scope.launch {
            getMainStream().appendLine(StyledString("Closed connection to server."))
        }
    }

    private suspend fun disconnected() {
        if (!disconnected.value) {
            getMainStream().appendLine(
                StyledString(text = "Connection closed by server.", style = WarlockStyle.Echo),
            )
        }
        doDisconnect()
    }

    private fun doDisconnect() {
        try {
            socket.close()
        } catch (_: IOException) {
            // Ignore exception
        }
        _disconnected.value = true
    }

    private suspend fun rawPrint(text: String) {
        logComplete { text }
        logSimple { text }
        isPrompting = false
        val lines = text.split(newLinePattern)
        val mainStream = getMainStream()
        lines.dropLast(1).forEach { fullLine ->
            mainStream.appendPartialAndEol(StyledString(fullLine).applyMonospace())
        }
        mainStream.appendPartial(StyledString(lines.last()).applyMonospace(), isPrompt = false)
    }

    override suspend fun print(message: StyledString) {
        withContext(ioDispatcher) {
            val stream = getMainStream()
            stream.appendLine(if (monospace) message.applyMonospace() else message)
            notifyText(ClientTextEvent(message.toText(), stream.id))
        }
    }

    suspend fun printCommand(command: String) {
        withContext(ioDispatcher) {
            val styled = StyledString(command, WarlockStyle.Command)
            val stream = getMainStream()
            stream.appendPartialAndEol(if (monospace) styled.applyMonospace() else styled)
            notifyText(ClientTextEvent(command, stream.id))
        }
    }

    override suspend fun debug(message: String) {
        appendClientLine(StyledString(message), getStream("debug"))
    }

    override suspend fun scriptDebug(message: String) {
        appendClientLine(StyledString(message), getStream("scriptoutput"))
    }

    // A line the client writes to one of its own streams. It is on [streamLines], like every
    // stream's, but not on [eventFlow], which has never carried these.
    private suspend fun appendClientLine(
        text: StyledString,
        stream: TextStream,
    ) {
        doAppendToStream(text, stream, false)
        // debug() has every line from the server: skip the copy unless someone wants it.
        if (!streamLineFeed.isWatched(stream.id)) return
        val plain = text.toText()
        if (plain.isNotBlank()) {
            streamLineFeed.send(ClientTextEvent(plain, stream.id))
        }
    }

    override suspend fun getStream(name: String): TextStream = windowRegistry.getOrCreateStream(name)

    override fun setMaxTypeAhead(value: Int) {
        maxTypeAhead = value.coerceAtLeast(0)
    }

    private suspend fun notifyListeners(event: ClientEvent) {
        _eventFlow.emit(event)
    }

    // A main-window line written by the client itself rather than parsed from a stream.
    private suspend fun notifyText(event: ClientTextEvent) {
        if (streamLineFeed.isWatched(event.streamId)) streamLineFeed.send(event)
        notifyListeners(event)
    }

    fun setProxy(proxy: WarlockProxy) {
        this.proxy = proxy
        proxy.stdOut
            .onEach {
                logger.d { "Proxy output: $it" }
                scriptDebug(it)
            }.catch {
                logger.e(it) { "Error reading stdout" }
            }.launchIn(scope)
        proxy.stdErr
            .onEach {
                logger.d { "Proxy error: $it" }
                appendClientLine(StyledString(it, listOf(WarlockStyle.Error)), getStream("scriptoutput"))
            }.catch {
                logger.e(it) { "Error reading stderr" }
            }.launchIn(scope)
    }

    private suspend fun addWindow(window: WraythStreamWindow) {
        val stream = getStream(window.name)
        stream.showTimestamps(window.timestamp)
        stream.setApplyStyling(window.applyStyling)
        windows[window.name] = window
        lateinit var info: WindowInfo
        _windowInfo.update { windowInfo ->
            val existing = windowInfo.firstOrNull { it.name == window.name }
            info =
                WindowInfo(
                    name = window.name,
                    title = window.title,
                    subtitle = window.subtitle,
                    windowType = WindowType.STREAM,
                    showTimestamps = window.timestamp,
                    backgroundImage = existing?.backgroundImage,
                    nameFilterOption = window.nameFilterOption,
                    location = WindowLocation.fromProtocol(window.location),
                    followsNewText = !window.scrollsManually,
                )
            windowInfo.replaceOrAdd(info) { it.name == window.name }
        }
        notifyListeners(
            ClientWindowInfoEvent(info),
        )
    }

    /**
     * Describes the client's own Timers window without opening it, so that one the character's saved
     * layout restores has its title and contents before any pulse.
     */
    private suspend fun announceTimersWindow() {
        // Placed and sized as the game's own timer panels (Buffs, Cooldowns) are.
        val info =
            WindowInfo(
                name = TIMERS_WINDOW,
                title = "Timers",
                subtitle = null,
                windowType = WindowType.PANEL,
                showTimestamps = false,
                backgroundImage = null,
                location = WindowLocation.RIGHT,
                requestedHeight = 150,
            )
        _windowInfo.update { it + info }
        notifyListeners(ClientWindowInfoEvent(info))
    }

    /** Opens the Timers window, the first time it is asked to. */
    private suspend fun openTimersWindow() {
        if (timersWindowOpened) return
        timersWindowOpened = true
        notifyListeners(ClientOpenWindowEvent(name = TIMERS_WINDOW))
    }

    /** Counts the Timers window's rows down, on the last pulse's own second boundaries. */
    private suspend fun keepTimersCurrent() {
        val panel = windowRegistry.getOrCreatePanel(TIMERS_WINDOW)
        combine(_lastPulse, _disconnected) { pulse, disconnected -> pulse.takeUnless { disconnected } }
            .collectLatest { pulse ->
                // Timed from here rather than from the pulse's own time: that is on the game's
                // clock, which getCurrentTime() corrects as prompts come in, and a correction would
                // move the countdown.
                val received = TimeSource.Monotonic.markNow()
                do {
                    val sincePulse = received.elapsedNow()
                    pulseTimerObjects(pulse, sincePulse).forEach { panel.setObject(it) }
                    panel.updateState()
                    if (pulse == null) break
                    delay((1000L - sincePulse.inWholeMilliseconds.mod(1000L)).milliseconds)
                    // Past two pulses' time neither row changes any more.
                } while (sincePulse <= (pulse.minSeconds * 2).seconds)
            }
    }

    /**
     * Describes the World Events window as the game does. The game only declares it when it has an
     * event to send, and a saved layout can restore it at a login that has none.
     */
    private suspend fun announceWorldEventsWindow() {
        if (WORLD_EVENTS_WINDOW in windows) return
        addWindow(
            WraythStreamWindow(
                name = WORLD_EVENTS_WINDOW,
                title = "World Events",
                subtitle = null,
                ifClosed = null,
                styleIfClosed = null,
                timestamp = false,
                location = "center",
            ),
        )
    }

    /** Lists the event in the World Events window until it expires, opening the window for it. */
    private suspend fun showWorldEvent(event: WraythWorldEventEvent) {
        announceWorldEventsWindow()
        val message = StyledString(event.message)
        val text = if (event.realm.isBlank()) message else StyledString("${event.realm}: ", WarlockStyle.Bold) + message
        // The line is a component of its own, so that emptying it takes the line out of the window
        // and leaves the others alone. Its content goes first: the line is rendered as it is added.
        val stream = getStream(WORLD_EVENTS_WINDOW)
        val component = "worldEvent${worldEventCount++}"
        stream.updateComponent(component, text)
        stream.appendLine(
            text = StyledString(persistentListOf(StyledStringVariable(name = component, styles = persistentListOf()))),
            ignoreWhenBlank = true,
        )
        if (streamLineFeed.isWatched(stream.id)) {
            streamLineFeed.send(ClientTextEvent(text.toText(), stream.id))
        }
        notifyListeners(ClientOpenWindowEvent(name = WORLD_EVENTS_WINDOW))
        val expiresAt = clock.now() + event.expiresInMinutes.minutes
        scope.launch {
            // Looks at the clock every minute rather than waiting once for the whole time: the
            // timer behind delay stops while the device sleeps, and the notice's time does not.
            while (true) {
                val remaining = expiresAt - clock.now()
                if (remaining <= Duration.ZERO) break
                delay(minOf(remaining, 1.minutes))
            }
            stream.updateComponent(component, StyledString())
        }
    }

    override fun getComponents(): Map<String, StyledString> = components

    override fun getComponent(name: String): StyledString? = components.getIgnoringCase(name)

    override fun close() {
        scope.cancel()
        if (!socket.isClosed) {
            socket.close()
        }
        proxy?.close()
        proxy = null
        _disconnected.value = true
    }

    private suspend fun logComplete(message: () -> String) {
        logMutex.withLock {
            val name = logName
            if (name != null) {
                fileLogging.logComplete(name, message)
            } else {
                logBuffer.add { fileLogging.logComplete(logName!!, message) }
            }
        }
    }

    private suspend fun logSimple(message: () -> String) {
        logMutex.withLock {
            val name = logName
            if (name != null) {
                fileLogging.logSimple(name, message)
            } else {
                logBuffer.add { fileLogging.logSimple(logName!!, message) }
            }
        }
    }

    private suspend fun getMainStream() = getStream("main")

    private fun replaceTemplateSymbols(
        text: String,
        cmdNoun: String?,
        cmdId: String?,
        eventNoun: String?,
    ): String =
        text
            .replace("@", cmdNoun ?: "")
            .replace("#", cmdId?.let { "#$it" } ?: "")
            .replace("%", eventNoun ?: "")
}

val TextStream?.isMainStream
    get() = this == null || this.id == "main"

private sealed interface DynaStreamTarget {
    // A panel's streamBox, gathering the dynaStream's text until it closes.
    data class Box(
        val id: String,
    ) : DynaStreamTarget

    // A stream window, written to as a pushStream would be.
    data object Stream : DynaStreamTarget
}

// A streamBox as last sent to [panelId], with whatever dynaStream text it holds by now.
private data class StreamBoxSlot(
    val panelId: String,
    val box: PanelObject.StreamBox,
)

private val windowsAbsolutePathRegex = Regex("^[A-Za-z]:[\\\\/].*")

private fun resolveBackgroundImage(image: String): String {
    val path = image.trim()
    if (path.startsWith('/')) {
        return "file://$path"
    }
    if (windowsAbsolutePathRegex.matches(path)) {
        return "file:///${path.replace('\\', '/')}"
    }
    return path
}
