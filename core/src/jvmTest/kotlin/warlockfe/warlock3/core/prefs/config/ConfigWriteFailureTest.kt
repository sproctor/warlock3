package warlockfe.warlock3.core.prefs.config

import dev.eav.tomlkt.Toml
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.core.prefs.SettingsProblems
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A settings file that cannot be written must not fail silently: nobody awaits these saves. */
class ConfigWriteFailureTest {
    private val fs = SystemFileSystem
    private val character = "gs4:tholan"
    private lateinit var dir: Path
    private lateinit var problems: SettingsProblems

    @BeforeTest
    fun setUp() {
        dir = Path(Files.createTempDirectory("config-write-failure-test").toAbsolutePath().toString())
        problems = SettingsProblems(dir.toString())
    }

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    @AfterTest
    fun tearDown() {
        java.nio.file.Path
            .of(dir.toString())
            .deleteRecursively()
    }

    private suspend fun characterStore() = CharacterConfigStore(dir.toString(), fs, problems).also { it.load() }

    private suspend fun clientStore() = ClientConfigStore(dir.toString(), fs, problems).also { it.load() }

    private suspend fun CharacterConfigStore.setVariable(
        name: String,
        value: String,
    ) = mutate(character) { it.copy(variables = it.variables + (name to value)) }

    private val variablesFile get() = Path(Path(Path(Path(dir, "characters"), "gs4"), "tholan"), "variables.toml")

    @Test
    fun theUserIsToldWhichCharacterFileWasNotSaved() =
        runBlocking {
            val store = characterStore()
            breakWrites(variablesFile)

            assertFalse(store.setVariable("health", "100"))

            assertEquals(
                "Warlock could not save variables.toml for gs4:tholan.",
                problems.current.value?.headline,
            )
        }

    @Test
    fun theUserIsToldWhenAnAppSettingWasNotSaved() =
        runBlocking {
            val store = clientStore()
            breakWrites(Path(dir, "client.toml"))

            assertFalse(store.mutateClient { it.copy(theme = "DARK") })

            assertEquals("Warlock could not save client.toml.", problems.current.value?.headline)
        }

    @Test
    fun aFolderThatCannotBeMadeIsReportedToo() =
        runBlocking {
            val store = characterStore()
            java.io.File(dir.toString(), "characters").writeText("in the way")

            assertFalse(store.setVariable("health", "100"))

            assertContains(assertNotNull(problems.current.value).headline, "variables.toml")
        }

    @Test
    fun aChangeThatWasNotSavedIsKept_andSavedWithTheNext() =
        runBlocking {
            val store = characterStore()
            val client = clientStore()
            assertTrue(store.setVariable("health", "50"))
            assertTrue(client.mutateClient { it.copy(theme = "LIGHT") })
            breakWrites(variablesFile)
            breakWrites(Path(dir, "client.toml"))

            store.setVariable("health", "100")
            store.setVariable("mana", "7")
            client.mutateClient { it.copy(theme = "DARK") }
            client.mutateClient { it.copy(scrollback = 500) }

            assertEquals(mapOf("health" to "100", "mana" to "7"), store.current(character).variables)
            assertEquals("DARK", client.currentClient().theme)

            mendWrites(variablesFile)
            mendWrites(Path(dir, "client.toml"))
            // A change to something else is enough.
            assertTrue(store.mutate(character) { it.copy(settings = it.settings.copy(typeahead = 3)) })
            assertTrue(client.mutateClient { it.copy(markLinks = false) })

            assertEquals(mapOf("health" to "100", "mana" to "7"), characterStore().current(character).variables)
            assertEquals("DARK", clientStore().currentClient().theme)
            assertEquals(500, clientStore().currentClient().scrollback)
        }

    /** Scripts save variables all the time: one file that stays broken must not keep coming back. */
    @Test
    fun otherFilesSavingDoesNotBringADismissedReportBack() =
        runBlocking {
            val store = characterStore()
            val client = clientStore()
            breakWrites(variablesFile)
            store.setVariable("health", "100")
            problems.dismiss()

            client.mutateClient { it.copy(theme = "DARK") }
            store.setVariable("health", "99")
            assertNull(problems.current.value)

            mendWrites(variablesFile)
            store.setVariable("health", "98")
            breakWrites(variablesFile)
            store.setVariable("health", "97")
            assertNotNull(problems.current.value)
            Unit
        }

    @Test
    fun aFailureElsewhereIsReported_thoughTheFirstFileIsStillBroken() =
        runBlocking {
            val store = characterStore()
            val client = clientStore()
            breakWrites(variablesFile)
            store.setVariable("health", "100")
            problems.dismiss()
            client.mutateClient { it.copy(theme = "DARK") }

            breakWrites(Path(dir, "client.toml"))
            client.mutateClient { it.copy(theme = "LIGHT") }

            assertEquals("Warlock could not save client.toml.", problems.current.value?.headline)
        }

    /** The same while the first report is still on screen, where the second one can't be shown. */
    @Test
    fun aFailureBehindAReportIsReportedOnceThatIsDismissed() =
        runBlocking {
            val store = characterStore()
            val client = clientStore()
            breakWrites(variablesFile)
            breakWrites(Path(dir, "client.toml"))
            store.setVariable("health", "100")
            client.mutateClient { it.copy(theme = "DARK") }
            // Something else does save, so this isn't a disk that takes nothing.
            store.mutate(character) { it.copy(settings = it.settings.copy(typeahead = 3)) }

            problems.dismiss()
            store.setVariable("health", "99")
            assertNull(problems.current.value)
            client.mutateClient { it.copy(theme = "LIGHT") }

            assertEquals("Warlock could not save client.toml.", problems.current.value?.headline)
        }

    @Test
    fun aDiskThatTakesNothingIsReportedOnce() =
        runBlocking {
            val store = characterStore()
            val client = clientStore()
            breakWrites(variablesFile)
            breakWrites(Path(dir, "client.toml"))
            store.setVariable("health", "100")
            problems.dismiss()

            client.mutateClient { it.copy(theme = "DARK") }

            assertNull(problems.current.value)
        }

    /** The watcher can tell of a save of ours only after the next one has failed. */
    @Test
    fun hearingOfAnEarlierSaveDoesNotUndoAChangeThatWasNotSaved() =
        runBlocking {
            val store = characterStore()
            store.setVariable("health", "50")
            breakWrites(variablesFile)
            store.setVariable("health", "100")

            store.reloadFile(variablesFile)
            assertEquals("100", store.current(character).variables["health"])

            // And it is still waiting to be saved.
            mendWrites(variablesFile)
            store.mutate(character) { it.copy(settings = it.settings.copy(typeahead = 3)) }
            assertEquals("100", characterStore().current(character).variables["health"])
        }

    @Test
    fun hearingOfSomeoneElsesSaveTakesIt() =
        runBlocking {
            val store = characterStore()
            store.setVariable("health", "50")
            breakWrites(variablesFile)
            store.setVariable("health", "100")

            java.io.File(variablesFile.toString()).writeText("[variables]\nhealth = \"7\"\n")
            store.reloadFile(variablesFile)

            assertEquals("7", store.current(character).variables["health"])
        }

    @Test
    fun theSameGoesForAnAppSettingsFile() =
        runBlocking {
            val file = Path(dir, "client.toml")
            val store =
                TomlFileStore(
                    path = file,
                    fileSystem = fs,
                    serializer = ClientConfig.serializer(),
                    toml = Toml { ignoreUnknownKeys = true },
                    default = ClientConfig(),
                    settingsProblems = problems,
                )
            store.mutate { it.copy(theme = "LIGHT") }
            breakWrites(file)
            store.mutate { it.copy(theme = "DARK") }

            store.reloadIfChanged()
            assertEquals("DARK", store.current().theme)

            java.io.File(file.toString()).writeText("theme = \"AUTO\"\n")
            store.reloadIfChanged()
            assertEquals("AUTO", store.current().theme)
        }
}

/** Makes every save of [file] fail, by putting a folder where the save writes its temporary file. */
internal fun breakWrites(file: Path) {
    check(java.io.File("$file.tmp").mkdirs())
}

internal fun mendWrites(file: Path) {
    check(java.io.File("$file.tmp").delete())
}
