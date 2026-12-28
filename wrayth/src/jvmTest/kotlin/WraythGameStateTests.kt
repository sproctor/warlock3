import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.core.client.ClientEvent
import warlockfe.warlock3.core.client.ClientOpenUrlEvent
import warlockfe.warlock3.core.client.ClientOpenWindowEvent
import warlockfe.warlock3.core.client.ClientWindowInfoEvent
import warlockfe.warlock3.core.prefs.SettingsProblems
import warlockfe.warlock3.core.prefs.config.ClientConfigStore
import warlockfe.warlock3.core.prefs.repositories.CharacterRepository
import warlockfe.warlock3.core.prefs.repositories.ClientSettingRepository
import warlockfe.warlock3.core.prefs.repositories.LoggingRepository
import warlockfe.warlock3.core.util.WarlockDirs
import warlockfe.warlock3.core.window.WindowLocation
import warlockfe.warlock3.core.window.WindowType
import warlockfe.warlock3.wrayth.network.WraythClient
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

// The game state a WraythClient keeps from tags the Wrayth client draws nothing for.
class WraythGameStateTests {
    @Test
    fun roomMetaSentAheadOfNavIsKept() {
        // As GemStone logs in: the room's <roommeta> comes a few lines before its <nav>
        val client =
            run(
                "<mode id=\"GAME\"/>",
                "<roommeta weather=\"0\" bonfire=\"0\" inside=\"0\" water=\"0\" sanctuary=\"0\" realm=\"7\" climate=\"6\" terrain=\"1\"/>",
                "<nav rm='4130023'/>",
            )
        assertEquals(6, client.roomMeta.value?.climate)
    }

    @Test
    fun movingSetsTheRoomAndForgetsTheLastRoomsCreatures() {
        val client =
            run(
                "<mode id=\"GAME\"/>",
                "<nav rm='4043031'/>",
                "<roommeta weather=\"0\" bonfire=\"0\" inside=\"0\" water=\"0\" sanctuary=\"0\" realm=\"7\" climate=\"6\" terrain=\"1\"/>",
                "<crtrStatus exist=\"64968701\" hostile=\"0\" disengaged=\"1\"/><prompt time=\"1787164544\">&gt;</prompt>",
            )
        assertEquals("4043031", client.roomId.value)
        assertEquals(6, client.roomMeta.value?.climate)
        assertEquals(setOf("64968701"), client.creatures.value.keys)

        val moved =
            run(
                "<mode id=\"GAME\"/>",
                "<nav rm='4043031'/>",
                "<roommeta realm=\"7\" climate=\"6\" terrain=\"1\"/>",
                "<crtrStatus exist=\"64968701\" hostile=\"0\" disengaged=\"1\"/>",
                "<nav/>",
            )
        assertNull(moved.roomId.value)
        assertTrue(moved.creatures.value.isEmpty())
    }

    @Test
    fun aLaterCrtrStatusReplacesTheCreaturesEntry() {
        val client =
            run(
                "<mode id=\"GAME\"/>",
                "<crtrStatus exist=\"1\" hostile=\"1\"/>",
                "<crtrStatus exist=\"2\" hostile=\"1\"/>",
                "<crtrStatus exist=\"1\" hostile=\"1\" stunned=\"1\"/>",
            )
        assertEquals(listOf("stunned"), client.creatures.value["1"]?.effects)
        assertEquals(setOf("1", "2"), client.creatures.value.keys)
    }

    @Test
    fun roomMetaInAnotherStreamIsNotThisRoom() {
        val client =
            run(
                "<mode id=\"GAME\"/>",
                "<streamWindow id='thoughts' title='Thoughts'/>",
                "<pushStream id='thoughts'/><roommeta climate=\"6\" terrain=\"1\"/>far away<popStream/>",
            )
        assertNull(client.roomMeta.value)
    }

    // Lab-verified against Wrayth: a scroll='manual' window stays where it is as text arrives, while
    // scroll='auto' and a window with no scroll attribute both follow the newest line.
    @Test
    fun onlyAManualScrollWindowStopsFollowingNewText() {
        val client =
            run(
                "<mode id=\"GAME\"/>",
                "<streamWindow id='bounty' title='Bounties' scroll='manual' resident='true' ifClosed='' location='right'/>",
                "<streamWindow id='speech' title='Speech' scroll='auto' location='right' resident='true'/>",
                "<streamWindow id='death' title='Deaths' location='left' resident='true' timestamp='on'/>",
            )
        val follows = client.windowInfo.value.associate { it.name to it.followsNewText }
        assertEquals(false, follows["bounty"])
        assertEquals(true, follows["speech"])
        assertEquals(true, follows["death"])
    }

    @Test
    fun pulse() {
        val client = run("<mode id=\"GAME\"/>", "<pulse mana=\"1\"/>")
        val pulse = assertNotNull(client.lastPulse.value)
        assertTrue(pulse.manaNext)
    }

    @Test
    fun gemStoneOpensTheTimersWindowOnceAtLogin() {
        val login = arrayOf("<mode id=\"GAME\"/>", "<settingsInfo client=\"1.0.1.28\" major=\"21\" crc='1' instance='GS4'/>")
        // No pulse here: one would open the window by itself
        val events = mutableListOf<ClientEvent>()
        run(*login, events = events)
        assertEquals(listOf("warlocktimers"), opened(events))

        val pulsing = mutableListOf<ClientEvent>()
        run(*login, "<pulse mana=\"0\"/>", "<pulse mana=\"1\"/>", events = pulsing)
        assertEquals(listOf("warlocktimers"), opened(pulsing))

        val info =
            synchronized(events) { events.filterIsInstance<ClientWindowInfoEvent>().map { it.info } }
                .single { it.name == "warlocktimers" }
        assertEquals("Timers", info.title)
        assertEquals(WindowType.PANEL, info.windowType)
        assertEquals(WindowLocation.RIGHT, info.location)
    }

    @Test
    fun anotherGameOpensTheTimersWindowOnlyWhenItPulses() {
        val login = arrayOf("<mode id=\"GAME\"/>", "<settingsInfo client=\"1.0.1.28\" major=\"21\" crc='1' instance='DR'/>")
        val quiet = mutableListOf<ClientEvent>()
        run(*login, events = quiet)
        assertEquals(emptyList(), opened(quiet))
        // Described all the same: a saved layout may restore it before any pulse
        assertEquals(
            WindowType.PANEL,
            synchronized(quiet) { quiet.filterIsInstance<ClientWindowInfoEvent>().map { it.info } }
                .single { it.name == "warlocktimers" }
                .windowType,
        )

        val pulsing = mutableListOf<ClientEvent>()
        run(*login, "<pulse mana=\"0\"/>", events = pulsing)
        assertEquals(listOf("warlocktimers"), opened(pulsing))
    }

    private fun opened(events: MutableList<ClientEvent>): List<String> =
        synchronized(events) { events.filterIsInstance<ClientOpenWindowEvent>().map { it.name } }

    @Test
    fun objectivesAreGatheredBatchByBatch() {
        val client =
            run(
                "<mode id=\"GAME\"/>",
                "<objectives action='full-refresh'><objective id='17755' type='BOUNTY' state='active' name='Slay Grizzled Creature'>" +
                    "<task text='Slay creatures in the Rift'/></objective>" +
                    "<objective id='24542' type='QUEST' state='active' name='Artificer Research'>" +
                    "<task text='Unbind a Gemstone' count='1' max='1' done='t'/></objective></objectives>",
                "<objectives action='delete-objective'><objective id='17755' type='BOUNTY'/></objectives>",
                // Outside <objectives>, these are nothing to do with them
                "<objective id='1' type='QUEST'/><task text='stray'/>",
            )
        val objectives = client.objectives.value
        assertEquals(listOf("QUEST-24542"), objectives.map { it.key })
        assertEquals(listOf("Unbind a Gemstone"), objectives.single().tasks.map { it.text })
    }

    @Test
    fun theClientsOwnWindowsReachASubscriberThatWasThereBeforeConnect() {
        // Announced on connect, not on construction, which would be before the game screen listens.
        val events = mutableListOf<ClientEvent>()
        run("<mode id=\"GAME\"/>", events = events)
        val announced = synchronized(events) { events.filterIsInstance<ClientWindowInfoEvent>().map { it.info.name } }
        assertEquals(listOf("warlockscripts", "scriptoutput", "debug"), announced.take(3))
    }

    @Test
    fun aLinkThatIsOnlyAPathOpensOnPlayNet() {
        val events = mutableListOf<ClientEvent>()
        run(
            "<mode id=\"GAME\"/>",
            "<LaunchURL src=\"/gs4/play/cm/loader.asp?uname=X&amp;time=1:2\"/>",
            "<LaunchURL src=\"https://example.com/page\"/>",
            events = events,
        )
        val urls = synchronized(events) { events.filterIsInstance<ClientOpenUrlEvent>().map { it.url } }
        assertEquals(listOf("https://www.play.net/gs4/play/cm/loader.asp?uname=X&time=1:2", "https://example.com/page"), urls)
    }

    private fun run(
        vararg lines: String,
        events: MutableList<ClientEvent>? = null,
    ): WraythClient =
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val tempDir = Files.createTempDirectory("wrayth-state").toString()
            val configStore = ClientConfigStore(tempDir, SystemFileSystem)
            configStore.mutateClient { it.copy(logType = "NONE") }
            val dirs = WarlockDirs(homeDir = tempDir, dataDir = tempDir, configDir = tempDir, logDir = tempDir)
            val settings = ClientSettingRepository(InMemoryClientSettingDao(), configStore, dirs, SettingsProblems(tempDir))
            val client =
                WraythClient(
                    characterRepository = CharacterRepository(configStore),
                    windowRegistry = RecordingWindowRegistry(),
                    fileLogging = LoggingRepository(settings, scope),
                    ioDispatcher = Dispatchers.IO,
                    socket = ScriptedSocket(lines.toList()),
                    commandListStore = null,
                )
            if (events != null) {
                // Unconfined, so each event is recorded as it is emitted: all of them are in by the
                // time the client reports the disconnect.
                scope.launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
                    client.eventFlow.collect { synchronized(events) { events += it } }
                }
            }
            client.connect("key")
            withTimeout(10.seconds) { client.disconnected.first { it } }
            scope.cancel()
            client
        }
}
