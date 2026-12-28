import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.core.client.ClientEvent
import warlockfe.warlock3.core.client.ClientOpenWindowEvent
import warlockfe.warlock3.core.client.ClientTextEvent
import warlockfe.warlock3.core.prefs.SettingsProblems
import warlockfe.warlock3.core.prefs.config.ClientConfigStore
import warlockfe.warlock3.core.prefs.repositories.CharacterRepository
import warlockfe.warlock3.core.prefs.repositories.ClientSettingRepository
import warlockfe.warlock3.core.prefs.repositories.LoggingRepository
import warlockfe.warlock3.core.util.WarlockDirs
import warlockfe.warlock3.wrayth.network.WraythClient
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// GemStone's <worldEvent> notices, listed in the World Events window until they expire.
@OptIn(ExperimentalCoroutinesApi::class)
class WraythWorldEventTests {
    private val registry = RecordingWindowRegistry()
    private val events = mutableListOf<ClientEvent>()
    private val streamLines = mutableListOf<ClientTextEvent>()

    // How far the time of day has run ahead of the timers
    private var slept = Duration.ZERO

    // As GemStone sends it at login, on a line of its own
    private val declaredEvent =
        "<pushBold/><streamWindow id='worldEvents' title='World Events' ifClosed='' location='center' resident='true'/>" +
            "<pushStream id='worldEvents'/><worldEvent realm=\"Ebon Gate Festival\" expires=\"2144\" time=\"1792626372\">" +
            "Tonight's game is postponed.</worldEvent>"

    @Test
    fun anEventIsListedInItsWindowAndOpensIt() =
        withClient("<mode id=\"GAME\"/>", declaredEvent, "<popStream id='worldEvents'/>") {
            val line = "Ebon Gate Festival: Tonight's game is postponed."
            assertEquals(listOf(line), registry.shownLines("worldEvents"))
            assertEquals(listOf(ClientTextEvent(line, "worldEvents")), streamLines)
            assertEquals(listOf("worldEvents"), events.filterIsInstance<ClientOpenWindowEvent>().map { it.name })
            assertFalse(registry.lines("main").any { "postponed" in it })
        }

    @Test
    fun eachEventGoesWhenItsOwnMinutesAreUp() =
        withClient(
            "<mode id=\"GAME\"/>",
            "<worldEvent realm=\"Landing\" expires=\"5\">A long one</worldEvent>",
            "<worldEvent realm=\"Icemule\" expires=\"2\">A short one</worldEvent>",
        ) {
            val both = listOf("Landing: A long one", "Icemule: A short one")
            assertEquals(both, registry.shownLines("worldEvents"))
            advanceTimeBy(2.minutes)
            assertEquals(both, registry.shownLines("worldEvents"))
            runCurrent()
            assertEquals(listOf("Landing: A long one"), registry.shownLines("worldEvents"))
            advanceTimeBy(3.minutes)
            runCurrent()
            assertEquals(emptyList(), registry.shownLines("worldEvents"))
        }

    @Test
    fun anEventThatRanOutWhileTheDeviceSleptGoesWithinAMinuteOfWaking() =
        withClient("<mode id=\"GAME\"/>", "<worldEvent realm=\"Landing\" expires=\"30\">A notice</worldEvent>") {
            advanceTimeBy(5.minutes)
            runCurrent()
            // Asleep, the time of day moves on and the timers do not.
            slept = 40.minutes
            assertEquals(listOf("Landing: A notice"), registry.shownLines("worldEvents"))
            advanceTimeBy(1.minutes)
            runCurrent()
            assertEquals(emptyList(), registry.shownLines("worldEvents"))
        }

    @Test
    fun anEventOutsideItsStreamStaysOutOfTheTextAroundIt() =
        withClient("<mode id=\"GAME\"/>", "before <worldEvent expires=\"5\">A notice</worldEvent>after") {
            assertTrue("before after" in registry.lines("main"))
            assertEquals(listOf("A notice"), registry.shownLines("worldEvents"))
        }

    @Test
    fun aGemStoneLoginDescribesTheWindowWithoutOpeningIt() =
        withClient("<mode id=\"GAME\"/>", "<settingsInfo client=\"1.0.1.28\" major=\"21\" crc='1' instance='GS4'/>") { client ->
            val info = client.windowInfo.value.single { it.name == "worldEvents" }
            assertEquals("World Events", info.title)
            assertFalse(events.filterIsInstance<ClientOpenWindowEvent>().any { it.name == "worldEvents" })
        }

    /** Feeds [lines] to a client on virtual time, and runs [check] once it has read them all. */
    private fun withClient(
        vararg lines: String,
        check: suspend TestScope.(WraythClient) -> Unit,
    ) = runTest {
        val tempDir = Files.createTempDirectory("wrayth-world-events").toString()
        val configStore = ClientConfigStore(tempDir, SystemFileSystem)
        configStore.mutateClient { it.copy(logType = "NONE") }
        val dirs = WarlockDirs(homeDir = tempDir, dataDir = tempDir, configDir = tempDir, logDir = tempDir)
        val settings = ClientSettingRepository(InMemoryClientSettingDao(), configStore, dirs, SettingsProblems(tempDir))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val client =
            WraythClient(
                characterRepository = CharacterRepository(configStore),
                windowRegistry = registry,
                fileLogging = LoggingRepository(settings, CoroutineScope(backgroundScope.coroutineContext + dispatcher)),
                ioDispatcher = dispatcher,
                socket = ScriptedSocket(lines.toList()),
                commandListStore = null,
                clock =
                    object : Clock {
                        override fun now() = Instant.fromEpochMilliseconds(testScheduler.currentTime) + slept
                    },
            )
        backgroundScope.launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            client.eventFlow.collect { events += it }
        }
        backgroundScope.launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            client.streamLines("worldEvents").collect { streamLines += it }
        }
        client.connect("key")
        runCurrent()
        assertTrue(client.disconnected.value)
        check(client)
        client.close()
    }
}
