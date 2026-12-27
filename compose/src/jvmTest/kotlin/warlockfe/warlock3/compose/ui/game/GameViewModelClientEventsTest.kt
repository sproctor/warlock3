package warlockfe.warlock3.compose.ui.game

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.room3.Room
import kotlinx.collections.immutable.persistentHashSetOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.compose.AppContainer
import warlockfe.warlock3.compose.crash.CrashReporter
import warlockfe.warlock3.compose.crash.CrashReporting
import warlockfe.warlock3.compose.model.GameScreen
import warlockfe.warlock3.compose.model.GameState
import warlockfe.warlock3.compose.openPrefsDatabase
import warlockfe.warlock3.core.client.ClientCompassEvent
import warlockfe.warlock3.core.client.ClientEvent
import warlockfe.warlock3.core.client.SendCommandType
import warlockfe.warlock3.core.client.StreamLineFeed
import warlockfe.warlock3.core.client.WarlockClient
import warlockfe.warlock3.core.client.WarlockMenuData
import warlockfe.warlock3.core.compass.Direction
import warlockfe.warlock3.core.macro.MacroKeyCombo
import warlockfe.warlock3.core.prefs.PrefsDatabase
import warlockfe.warlock3.core.prefs.models.AliasEntity
import warlockfe.warlock3.core.text.StyledString
import warlockfe.warlock3.core.util.SoundPlayer
import warlockfe.warlock3.core.util.WarlockDirs
import warlockfe.warlock3.core.window.TextStream
import warlockfe.warlock3.core.window.WindowInfo
import warlockfe.warlock3.core.window.WindowRegistry
import java.nio.file.Files
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * The game screen has to hear what the server sends the moment it is connected. The client's
 * eventFlow has no replay, and its read loop starts on connect, so a game screen that subscribed
 * afterwards - or only queued its subscription on a busy main thread - lost the first compass and
 * the windows the game opens on login, and nothing ever sent them again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelClientEventsTest {
    private lateinit var dir: java.nio.file.Path
    private lateinit var database: PrefsDatabase

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("game-view-model-events-test")
    }

    @OptIn(ExperimentalPathApi::class)
    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        if (::database.isInitialized) database.close()
        dir.deleteRecursively()
    }

    /**
     * A client whose read loop emits [firstEvent] as soon as it starts, before anything else runs, or
     * whose connect throws [failure] if there is one.
     */
    private class EagerClient(
        private val firstEvent: ClientEvent,
        private val windowRegistry: WindowRegistry,
        private val failure: Exception? = null,
    ) : WarlockClient {
        override val eventFlow = MutableSharedFlow<ClientEvent>(extraBufferCapacity = 256)

        var closed = false

        override suspend fun connect(key: String) {
            failure?.let { throw it }
            eventFlow.emit(firstEvent)
        }

        private val streamLineFeed = StreamLineFeed()

        override fun streamLines(stream: String) = streamLineFeed.linesOf(stream)

        override val roundTimeEnd = MutableStateFlow<Long?>(null)
        override val castTimeEnd = MutableStateFlow<Long?>(null)
        override val gameName = MutableStateFlow<String?>(null)
        override val characterName = MutableStateFlow<String?>(null)
        override val leftHand = MutableStateFlow<String?>(null)
        override val rightHand = MutableStateFlow<String?>(null)
        override val spellHand = MutableStateFlow<String?>(null)
        override val indicators = MutableStateFlow<Set<String>>(emptySet())
        override val menuData = MutableStateFlow(WarlockMenuData(0, emptyList()))
        override val characterId = MutableStateFlow<String?>(null)
        override val windowInfo = MutableStateFlow<List<WindowInfo>>(emptyList())
        override val disconnected = MutableStateFlow(false)

        override fun getCurrentTime(): Instant = Clock.System.now()

        override fun disconnect() = Unit

        val sent = mutableListOf<String>()

        override suspend fun sendCommand(line: String): SendCommandType {
            sent += line
            return SendCommandType.COMMAND
        }

        override suspend fun sendCommandDirect(command: String) = Unit

        override suspend fun sendWidgetCommand(
            command: String,
            echo: String?,
        ) = Unit

        override fun requestMenu(
            exist: String,
            noun: String?,
        ) = 0

        override suspend fun print(message: StyledString) = Unit

        override suspend fun debug(message: String) = Unit

        override suspend fun scriptDebug(message: String) = Unit

        override suspend fun getStream(name: String): TextStream = windowRegistry.getOrCreateStream(name)

        override fun getComponents(): Map<String, StyledString> = emptyMap()

        override fun getComponent(name: String): StyledString? = null

        override fun setMaxTypeAhead(value: Int) = Unit

        override fun close() {
            closed = true
        }
    }

    private suspend fun appContainer(ioDispatcher: CoroutineDispatcher): AppContainer {
        database =
            openPrefsDatabase(
                directory = Path(dir.toString()),
                fileSystem = SystemFileSystem,
                builderFactory = { filename -> Room.databaseBuilder<PrefsDatabase>(name = filename) },
            )
        return AppContainer(
            database = database,
            warlockDirs =
                WarlockDirs(
                    homeDir = dir.toString(),
                    dataDir = dir.resolve("data").toString(),
                    configDir = dir.toString(),
                    logDir = dir.resolve("logs").toString(),
                ),
            fileSystem = SystemFileSystem,
            soundPlayer =
                object : SoundPlayer {
                    override suspend fun playSound(filename: String): String? = null
                },
            warlockProxyFactory = { throw UnsupportedOperationException() },
            crashReporting =
                CrashReporting(
                    configDir = dir.toString(),
                    dataDir = dir.resolve("data").toString(),
                    fileSystem = SystemFileSystem,
                    reporter =
                        object : CrashReporter {
                            override fun start(onReport: (eventId: String, json: String) -> Unit) = Unit

                            override fun stop() = Unit
                        },
                    background = Dispatchers.Unconfined,
                ),
            ioDispatcher = ioDispatcher,
        )
    }

    @Test
    fun anEventSentTheMomentTheClientStartsReachesTheGameScreen() =
        runTest {
            // A main thread and a background pool that run nothing until told to, as busy ones would:
            // anything the view model only queues there has not happened yet when the client starts
            // reading.
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val container = appContainer(StandardTestDispatcher(testScheduler))
            val exits = persistentHashSetOf(Direction("n"), Direction("e"), Direction("out"))
            val windowRegistry = container.windowRegistryFactory.create()
            val client = EagerClient(ClientCompassEvent(exits), windowRegistry)

            val gameState = GameState()

            container.gameViewModelFactory.connect(
                client = client,
                key = "key",
                windowRegistry = windowRegistry,
                gameState = gameState,
            )
            advanceUntilIdle()

            val viewModel = assertIs<GameScreen.ConnectedGameState>(gameState.screen).viewModel
            assertEquals(exits, viewModel.compassState.value)
            viewModel.close()
            advanceUntilIdle()
        }

    @Test
    fun aClientThatFailsToStartIsClosedAndNeverShown() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val container = appContainer(StandardTestDispatcher(testScheduler))
            val windowRegistry = container.windowRegistryFactory.create()
            val failure = IllegalStateException("no character")
            val client = EagerClient(ClientCompassEvent(persistentHashSetOf()), windowRegistry, failure)
            val gameState = GameState()

            val thrown =
                assertFailsWith<IllegalStateException> {
                    container.gameViewModelFactory.connect(
                        client = client,
                        key = "key",
                        windowRegistry = windowRegistry,
                        gameState = gameState,
                    )
                }
            advanceUntilIdle()

            assertSame(failure, thrown)
            assertTrue(client.closed)
            assertEquals(GameScreen.Dashboard, gameState.screen)
        }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun aMacroThatSendsTheEntryAppliesAliasesOnce() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val container = appContainer(StandardTestDispatcher(testScheduler))
            container.initialize()
            // What the alias makes still matches it, so applying it twice shows.
            container.aliasRepository.save(
                AliasEntity(id = Uuid.random(), characterId = "global", pattern = "^look", replacement = "look at"),
            )
            container.macroRepository.put("global", MacroKeyCombo(keyCode = Key.F1.keyCode), "look\\r")
            val windowRegistry = container.windowRegistryFactory.create()
            val client = EagerClient(ClientCompassEvent(persistentHashSetOf()), windowRegistry)
            client.characterId.value = "gs3:bob"
            val gameState = GameState()
            container.gameViewModelFactory.connect(
                client = client,
                key = "key",
                windowRegistry = windowRegistry,
                gameState = gameState,
            )
            advanceUntilIdle()

            val viewModel = assertIs<GameScreen.ConnectedGameState>(gameState.screen).viewModel
            assertTrue(viewModel.handleKeyPress(KeyEvent(Key.F1, KeyEventType.KeyDown)))
            advanceUntilIdle()

            assertEquals(listOf("look at"), client.sent)
            viewModel.close()
            advanceUntilIdle()
        }
}
