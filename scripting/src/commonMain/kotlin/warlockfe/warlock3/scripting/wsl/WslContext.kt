package warlockfe.warlock3.scripting.wsl

import kotlinx.collections.immutable.persistentHashMapOf
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.files.FileSystem
import warlockfe.warlock3.core.client.ClientNavEvent
import warlockfe.warlock3.core.client.ClientPromptEvent
import warlockfe.warlock3.core.client.ClientTextEvent
import warlockfe.warlock3.core.client.SendCommandType
import warlockfe.warlock3.core.client.WarlockClient
import warlockfe.warlock3.core.prefs.config.NameConfig
import warlockfe.warlock3.core.prefs.models.Highlight
import warlockfe.warlock3.core.prefs.repositories.HighlightRepository
import warlockfe.warlock3.core.prefs.repositories.NameRepository
import warlockfe.warlock3.core.prefs.repositories.VariableRepository
import warlockfe.warlock3.core.script.ScriptManager
import warlockfe.warlock3.core.script.ScriptStatus
import warlockfe.warlock3.core.text.StyleDefinition
import warlockfe.warlock3.core.text.StyledString
import warlockfe.warlock3.core.text.WarlockColor
import warlockfe.warlock3.core.text.WarlockStyle
import warlockfe.warlock3.core.text.toLayer
import warlockfe.warlock3.core.util.SoundPlayer
import warlockfe.warlock3.core.util.parseArguments
import warlockfe.warlock3.core.util.splitFirstWord
import warlockfe.warlock3.scripting.util.ScriptLoggingLevel
import warlockfe.warlock3.scripting.util.scriptSoundFile
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.plusAssign
import kotlin.concurrent.atomics.update
import kotlin.math.max
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

// TODO: generate constructor with a factory
class WslContext(
    private val client: WarlockClient,
    private val scriptManager: ScriptManager,
    val lines: List<WslLine>,
    val scriptInstance: WslScriptInstance,
    scope: CoroutineScope,
    private val variableRepository: VariableRepository,
    private val highlightRepository: HighlightRepository,
    private val nameRepository: NameRepository,
    private val commandHandler: suspend (String) -> SendCommandType,
    private val soundPlayer: SoundPlayer,
    private val fileSystem: FileSystem,
) {
    // Set by the script and by its text listeners, which run on another thread, so the map itself is
    // immutable. Not a StateFlow: that skips a write equal to what it holds, and WslStrings that
    // differ only in case are equal. Names are case-insensitive, so the keys are lowercase.
    private val scriptVariables =
        AtomicReference(
            persistentHashMapOf(
                "components" to WslComponents(client),
                "monstercount" to WslMonsterCount(client),
                "right" to WslVariable { client.rightHand.value },
                "left" to WslVariable { client.leftHand.value },
                "spell" to WslVariable { client.spellHand.value },
                "indicators" to WslVariable { client.indicators.value },
                "character" to WslVariable { client.characterName.value },
                "roundtime" to WslVariable { client.roundTimeEnd.value },
                "casttime" to WslVariable { client.castTimeEnd.value },
                "roomid" to WslVariable { client.roomId.value },
                "variables" to WslVariables(this),
                // What the counter and save commands set, which can be used before either has run.
                "c" to WslNumber(0.0),
                "s" to WslString(""),
            ),
        )

    private val matches = mutableListOf<WslMatch>()

    // The script changes these while the event collector goes round them on another thread, so the
    // list itself is immutable: a line goes to the listeners there were when it arrived.
    private val listeners = AtomicReference(persistentListOf<Pair<String, suspend (String) -> Unit>>())

    private val frameStack =
        mutableListOf(
            WslFrame(0),
        )
    private val currentFrame: WslFrame
        get() = frameStack.last()

    private var loggingLevel = 20

    private var maxTypeAhead = 2
    private val typeAhead = AtomicInt(0)

    private val navChannel = Channel<Unit>(0)
    private val promptChannel = Channel<Unit>(0)

    init {
        client.eventFlow
            .onEach { event ->
                when (event) {
                    is ClientPromptEvent -> {
                        typeAhead.update { max(0, it - 1) }
                        promptChannel.trySend(Unit)
                    }

                    is ClientTextEvent -> {
                        listeners.load().forEach { (_, action) ->
                            action(event.text)
                        }
                    }

                    ClientNavEvent -> {
                        navChannel.trySend(Unit)
                    }

                    else -> {}
                }
            }.launchIn(scope)
    }

    suspend fun executeCommand(commandLine: String) {
        if (commandLine.isBlank()) return
        val lineNumber = currentFrame.lineNumber
        log(ScriptLoggingLevel.VERBOSE, "Line $lineNumber: $commandLine")

        val (commandName, args) = commandLine.splitFirstWord()
        val command =
            wslCommands[commandName.lowercase()]
                ?: throw WslRuntimeException("Invalid command \"$commandName\" on line $lineNumber")
        command(this, args ?: "")
    }

    fun lookupVariable(name: String): WslValue? {
        currentFrame.lookupVariable(name)?.let { return it }
        scriptVariables.load()[name.lowercase()]?.let { return it }
        lookupStoredVariable(name)?.let { return WslString(it) }
        return null
    }

    // Reads a stored variable from the source of truth (the config store, via the repository) rather
    // than a cached snapshot, so a lookup right as the script starts can't race a stale copy.
    private fun lookupStoredVariable(name: String): String? {
        val characterId = client.characterId.value?.lowercase() ?: return null
        return variableRepository.getVariable(characterId, name)
    }

    fun hasScriptVariable(name: String): Boolean = scriptVariables.load().containsKey(name.lowercase())

    suspend fun setStoredVariable(
        name: String,
        value: String,
    ) {
        client.characterId.value?.let { variableRepository.put(it.lowercase(), name, value) }
        log(ScriptLoggingLevel.INFO, "SetVariable: $name=$value")
    }

    suspend fun deleteStoredVariable(name: String) {
        client.characterId.value?.let { variableRepository.delete(it.lowercase(), name) }
        log(ScriptLoggingLevel.INFO, "DeleteVariable: $name")
    }

    suspend fun setScriptVariable(
        name: String,
        value: WslValue,
    ) {
        setScriptVariableRaw(name, value)
        log(ScriptLoggingLevel.DEBUG, "Set script variable \"$name\" to $value")
    }

    fun setScriptVariableRaw(
        name: String,
        value: WslValue,
    ) {
        scriptVariables.update { it.putting(name.lowercase(), value) }
    }

    suspend fun deleteScriptVariable(name: String) {
        scriptVariables.update { it.removing(name.lowercase()) }
        log(ScriptLoggingLevel.DEBUG, "Deleted script variable: $name")
    }

    suspend fun setLocalVariable(
        name: String,
        value: WslValue,
    ) {
        currentFrame.setVariable(name, value)
        log(ScriptLoggingLevel.DEBUG, "Set local variable \"$name\" to $value")
    }

    suspend fun deleteLocalVariable(name: String) {
        currentFrame.deleteVariable(name)
        log(ScriptLoggingLevel.DEBUG, "Deleted local variable: $name")
    }

    fun getNextLine(): WslLine? {
        val currentLine = currentFrame.nextLine()
        if (currentLine >= lines.size) {
            return null
        }
        return lines[currentLine]
    }

    /** Makes the line at [index] the current one, so that the one after it is next. */
    fun enterLine(index: Int) = currentFrame.enterLine(index)

    /** Makes the line at [index] the next one. */
    fun goto(index: Int) = currentFrame.goto(index)

    fun stop() {
        scriptInstance.stop()
    }

    suspend fun echo(message: String) {
        client.print(StyledString(message, WarlockStyle.Echo))
    }

    suspend fun printToStream(
        stream: String,
        message: String,
    ) {
        client.getStream(stream).appendLine(StyledString(message))
    }

    suspend fun log(
        level: ScriptLoggingLevel,
        message: String,
    ) {
        log(level.level, message)
    }

    suspend fun log(
        level: Int,
        message: String,
    ) {
        if (level >= loggingLevel) {
            client.scriptDebug(message)
        }
    }

    fun setLoggingLevel(level: Int) {
        loggingLevel = level
    }

    suspend fun putCommand(command: String) {
        waitForRoundTime()
        sendCommand(command)
    }

    suspend fun sendCommand(command: String) {
        while (typeAhead.load() >= maxTypeAhead) {
            waitForPrompt()
        }
        val result = commandHandler(command)
        if (result == SendCommandType.COMMAND) {
            typeAhead += 1
        }
        log(ScriptLoggingLevel.VERBOSE, "Sent: $command")
        if (result == SendCommandType.SCRIPT) {
            stop()
        }
    }

    suspend fun runCommand(scriptCommand: String) {
        scriptManager.startScript(client, scriptCommand, commandHandler)
    }

    suspend fun goto(label: String) {
        var index = findLabel(label)
        if (index != -1) {
            log(ScriptLoggingLevel.DEBUG, "goto \"$label\" line $index")
        } else {
            index = findLabel(LABEL_ERROR)
            if (index != -1) {
                log(ScriptLoggingLevel.DEBUG, "goto \"labelError\" line $index")
            }
        }
        if (index == -1) {
            throw WslRuntimeException("Could not find label \"$label\".")
        }
        currentFrame.goto(index)
    }

    private fun findLabel(label: String): Int {
        val name = label.removeSuffix(":")
        return lines.indexOfFirst { line ->
            line.labels.any { it.equals(other = name, ignoreCase = true) }
        }
    }

    fun gosub(
        label: String,
        args: String,
    ) {
        val lineIndex = findLabel(label)
        if (lineIndex == -1) {
            throw WslRuntimeException("Could not find label \"$label\".")
        }
        frameStack.add(WslFrame(lineIndex))
        val parsedArgs = parseArguments(args)
        parsedArgs.forEachIndexed { i, s ->
            currentFrame.setVariable(
                name = "arg${i + 1}",
                value = WslString(s),
            )
        }
        currentFrame.setVariable(
            name = "args",
            value = WslMap(parsedArgs.mapIndexed { i, s -> i.toString() to WslString(s) }.toMap()),
        )
        currentFrame.setVariable(
            name = "argstr",
            value = WslString(args),
        )
    }

    fun gosubReturn() {
        if (frameStack.size > 1) {
            frameStack.removeAt(frameStack.lastIndex)
        } else {
            throw WslRuntimeException("Return called outside of a subroutine")
        }
    }

    suspend fun waitForNav() {
        log(ScriptLoggingLevel.DEBUG, "waiting for next room")
        navChannel.receive()
    }

    suspend fun waitForPrompt() {
        log(ScriptLoggingLevel.DEBUG, "waiting for next prompt")
        promptChannel.receive()
        scriptInstance.waitWhenSuspended()
    }

    suspend fun waitForText(
        text: String,
        ignoreCase: Boolean,
    ) {
        log(ScriptLoggingLevel.DEBUG, "waiting for text: $text")
        client.eventFlow.first {
            it is ClientTextEvent && it.text.contains(other = text, ignoreCase = ignoreCase)
        }
    }

    suspend fun waitForRegex(regex: Regex) {
        log(ScriptLoggingLevel.DEBUG, "waiting for regex: ${regex.pattern}")
        client.eventFlow.first {
            it is ClientTextEvent && regex.containsMatchIn(it.text)
        }
    }

    fun addMatch(match: WslMatch) {
        matches += match
    }

    /** Goes to the label of the first match, or to the next line when there is none in [timeout] seconds. */
    suspend fun matchWait(timeout: Float?) {
        if (matches.isEmpty()) {
            throw WslRuntimeException("matchWait called with no matches")
        }

        try {
            if (timeout == null) {
                gotoFirstMatch()
            } else if (withTimeoutOrNull(timeout.toDouble().seconds) { gotoFirstMatch() } == null) {
                log(ScriptLoggingLevel.DEBUG, "matchwait timed out")
            }
        } finally {
            matches.clear()
        }
    }

    private suspend fun gotoFirstMatch() {
        client.eventFlow.first { event ->
            if (event is ClientTextEvent && scriptInstance.status == ScriptStatus.Running) {
                for (match in matches) {
                    val text = match.match(event.text, currentFrame) ?: continue
                    log(ScriptLoggingLevel.DEBUG, "matched \"${match.label}\": $text")
                    goto(match.label)
                    return@first true
                }
            }
            false
        }
    }

    suspend fun waitForRoundTime() {
        log(ScriptLoggingLevel.DEBUG, "waiting for round time")
        while (true) {
            val roundEnd = client.roundTimeEnd.value?.let { Instant.fromEpochSeconds(it) + 1.seconds } ?: break
            val currentTime = client.getCurrentTime()
            if (roundEnd <= currentTime) {
                break
            }
            val duration = roundEnd - currentTime
            log(ScriptLoggingLevel.VERBOSE, "wait duration: ${duration}ms")
            delay(duration)
            scriptInstance.waitWhenSuspended()
        }
        log(ScriptLoggingLevel.VERBOSE, "done waiting for round time")
    }

    suspend fun addHighlight(
        pattern: String,
        style: StyleDefinition,
        matchPartialWord: Boolean,
        ignoreCase: Boolean,
        isRegex: Boolean,
        global: Boolean,
        sound: String?,
    ) {
        val characterId = if (global) "global" else client.characterId.value?.lowercase()
        characterId?.let { characterId ->
            highlightRepository.save(
                characterId,
                Highlight(
                    id = Uuid.random(),
                    pattern = pattern,
                    styles = mapOf(0 to style.toLayer()),
                    matchPartialWord = matchPartialWord,
                    ignoreCase = ignoreCase,
                    isRegex = isRegex,
                    sound = sound,
                ),
            )
        }
    }

    suspend fun addName(
        pattern: String,
        textColor: WarlockColor,
        backgroundColor: WarlockColor,
        global: Boolean,
        sound: String?,
    ) {
        val characterId = if (global) "global" else client.characterId.value?.lowercase()
        characterId?.let { characterId ->
            nameRepository.save(
                characterId,
                NameConfig(
                    id = Uuid.random().toString(),
                    text = pattern,
                    textColor = textColor,
                    backgroundColor = backgroundColor,
                    bold = false,
                    italic = false,
                    underline = false,
                    sound = sound,
                ),
            )
        }
    }

    suspend fun deleteHighlight(pattern: String) {
        client.characterId.value?.lowercase()?.let { characterId ->
            highlightRepository.deleteByPattern(characterId, pattern)
        }
    }

    suspend fun deleteName(pattern: String) {
        client.characterId.value?.lowercase()?.let { characterId ->
            nameRepository.deleteByText(characterId, pattern)
        }
    }

    fun addListener(
        name: String,
        action: suspend (String) -> Unit,
    ) {
        listeners.update { it.adding(name to action) }
    }

    fun removeListener(name: String) {
        listeners.update { current -> current.removingAll { (varName, _) -> varName == name } }
    }

    fun clearListeners() {
        listeners.store(persistentListOf())
    }

    fun setTypeahead(value: Int) {
        maxTypeAhead = value
    }

    suspend fun playSound(name: String) {
        val error = soundPlayer.playSound(scriptSoundFile(fileSystem, scriptInstance.file?.parent, name))
        if (error == null) {
            echo("Playing sound: $name")
        } else {
            echo("Could not play sound \"$name\". Reason: $error")
        }
    }
}
