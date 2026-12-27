package warlockfe.warlock3.core.script

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.core.prefs.config.ClientConfigStore
import warlockfe.warlock3.core.util.sha256Hex
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Downloading scripts from repositories, and keeping them as the repository has them. */
class ScriptRepositoryManagerTest {
    private lateinit var dir: java.nio.file.Path
    private lateinit var clientConfigStore: ClientConfigStore

    /** What the web has, by URL; anything else is a 404. */
    private val web = mutableMapOf<String, String>()
    private val fetched = mutableListOf<String>()

    private val main = "https://raw.githubusercontent.com/WarlockFE/scripts/HEAD"
    private val other = "https://example.com/scripts"

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("script-repository-test")
        clientConfigStore = ClientConfigStore(dir.resolve("config").toString(), SystemFileSystem)
    }

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val root get() = dir.resolve("downloads")

    private fun manager() =
        ScriptRepositoryManager(
            root = Path(root.toString()),
            clientConfigStore = clientConfigStore,
            fileSystem = SystemFileSystem,
            fetcher = { url, _ ->
                fetched += url
                web[url]?.encodeToByteArray() ?: throw IOException("HTTP 404 Not Found")
            },
            ioDispatcher = Dispatchers.IO,
        )

    /** Puts a repository of [scripts], each with the files it needs, on the web at [base]. */
    private fun publish(
        base: String,
        files: Map<String, String>,
        vararg scripts: Pair<String, List<String>>,
    ) {
        web.keys.removeAll { it.startsWith("$base/") }
        files.forEach { (path, text) -> web["$base/$path"] = text }
        val listed = files.entries.joinToString { (path, text) -> """"$path":{"sha256":"${sha256Hex(text)}","size":${text.length}}""" }
        val offered =
            scripts.joinToString { (file, needs) ->
                """{"file":"$file","description":"About $file","files":[${needs.joinToString { "\"$it\"" }}]}"""
            }
        web["$base/warlock-scripts.json"] = """{"format":1,"scripts":[$offered],"files":{$listed}}"""
    }

    private fun publishMain(
        go2: String = "go2 v1",
        map: String = "map v1",
        state: String = "state v1",
    ) = publish(
        main,
        mapOf("scripts/go2.lua" to go2, "scripts/show.lua" to "show v1", "lib/map/core.lua" to map, "lib/state.lua" to state),
        "scripts/go2.lua" to listOf("lib/map/core.lua", "lib/state.lua"),
        "scripts/show.lua" to listOf("lib/state.lua"),
    )

    private fun installedFile(path: String): java.nio.file.Path = root.listDirectoryEntries("WarlockFE-scripts-*").single().resolve(path)

    @Test
    fun theDefaultRepositoryIsThereUntilTheUserRemovesIt() =
        runBlocking {
            val manager = manager()
            assertEquals(listOf("WarlockFE/scripts"), manager.repositories().map { it.label })
            assertTrue(manager.autoUpdates())

            manager.addRepository("https://example.com/scripts")
            manager.addRepository("someone/else")
            // Already there, in other letters.
            manager.addRepository("Someone/Else")
            manager.removeRepository("warlockfe/scripts")
            manager.setAutoUpdates(false)

            // As the next launch reads them.
            clientConfigStore = ClientConfigStore(dir.resolve("config").toString(), SystemFileSystem)
            clientConfigStore.load()
            assertEquals(listOf("example.com/scripts", "someone/else"), manager().repositories().map { it.label })
            assertFalse(manager().autoUpdates())

            manager().removeRepository("someone/else")
            manager().removeRepository("https://example.com/scripts")
            assertEquals(emptyList(), manager().repositories())
            assertFailsWith<ScriptRepositoryException> { manager().removeRepository("someone/else") }
            Unit
        }

    @Test
    fun aScriptIsDownloadedWithTheFilesItNeeds() =
        runBlocking {
            publishMain()
            val manager = manager()
            assertEquals(emptyList(), manager.scriptDirs())
            var bytes = 0L

            val install = manager.install("GO2") { _, size -> bytes = size }

            assertEquals("go2", install.name)
            assertEquals("WarlockFE/scripts", install.repository.label)
            assertEquals(("go2 v1" + "map v1" + "state v1").length.toLong(), bytes)
            assertEquals("go2 v1", installedFile("scripts/go2.lua").readText())
            assertEquals("map v1", installedFile("lib/map/core.lua").readText())
            assertFalse(installedFile("scripts/show.lua").exists())
            assertEquals(listOf("go2"), manager().installed().map { it.name })
            assertEquals(listOf(installedFile("").toString()), manager().scriptDirs().map { it.toString() })
            // Nothing is left of the download itself.
            assertEquals(emptyList(), root.listDirectoryEntries("downloading-*"))
        }

    @Test
    fun anUpdateFetchesOnlyWhatChanged() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.install("go2")
            manager.install("show")
            assertEquals(listOf(ScriptUpdate.UpToDate("go2"), ScriptUpdate.UpToDate("show")), manager.update())

            publishMain(state = "state v2")
            fetched.clear()

            // The library both use is new for the two of them; the first to be updated brings it.
            assertEquals(ScriptUpdate.Updated("go2"), manager.update().first())
            assertEquals(listOf("$main/warlock-scripts.json", "$main/lib/state.lua"), fetched)
            assertEquals("state v2", installedFile("lib/state.lua").readText())
            assertEquals(listOf(ScriptUpdate.UpToDate("go2"), ScriptUpdate.UpToDate("show")), manager.update())
        }

    @Test
    fun aFileAScriptNoLongerNeedsGoesUnlessAnotherScriptUsesIt() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.install("go2")
            manager.install("show")
            publish(
                main,
                mapOf("scripts/go2.lua" to "go2 v2", "scripts/show.lua" to "show v1", "lib/state.lua" to "state v1"),
                "scripts/go2.lua" to emptyList(),
                "scripts/show.lua" to listOf("lib/state.lua"),
            )

            assertEquals(listOf(ScriptUpdate.Updated("go2")), manager.update(listOf("go2")))

            assertFalse(installedFile("lib/map").exists())
            assertEquals("state v1", installedFile("lib/state.lua").readText())
        }

    @Test
    fun aDownloadThatFailsPartWayChangesNothing() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.install("go2")
            publishMain(go2 = "go2 v2", map = "map v2")
            web.remove("$main/lib/map/core.lua")

            val missing = manager.update().single() as ScriptUpdate.Failed
            assertTrue("lib/map/core.lua could not be downloaded" in missing.reason, missing.reason)
            assertEquals("go2 v1", installedFile("scripts/go2.lua").readText())

            // Nor does a file that is not the one the index means.
            web["$main/lib/map/core.lua"] = "something else"
            val wrong = manager.update().single() as ScriptUpdate.Failed
            assertTrue("is not the file its index describes" in wrong.reason, wrong.reason)
            assertEquals("go2 v1", installedFile("scripts/go2.lua").readText())
            assertEquals(emptyList(), root.listDirectoryEntries("downloading-*"))

            web["$main/lib/map/core.lua"] = "map v2"
            assertEquals(listOf(ScriptUpdate.Updated("go2")), manager.update())
        }

    @Test
    fun aScriptTheUserChangedIsNotUpdatedOverTheirChanges() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.install("go2")
            installedFile("scripts/go2.lua").writeText("mine")
            // Nothing new to fetch, so nothing to say.
            assertEquals(listOf(ScriptUpdate.UpToDate("go2")), manager.update())

            publishMain(go2 = "go2 v2")
            val update = manager.update().single() as ScriptUpdate.Failed
            assertTrue("you have changed scripts/go2.lua" in update.reason, update.reason)
            assertEquals("mine", installedFile("scripts/go2.lua").readText())

            // Installing it again is how to have the repository's, and theirs is kept beside it.
            val kept = manager.install("go2").keptChanges
            assertEquals(listOf(installedFile("scripts/go2.lua.bak").toString()), kept)
            assertEquals("mine", installedFile("scripts/go2.lua.bak").readText())
            assertEquals("go2 v2", installedFile("scripts/go2.lua").readText())
            assertEquals(listOf(ScriptUpdate.UpToDate("go2")), manager.update())
        }

    @Test
    fun removingAScriptKeepsWhatOthersNeedAndWhatTheUserChanged() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.install("go2")
            manager.install("show")

            assertEquals(emptyList(), manager.remove("Go2"))
            assertFalse(installedFile("scripts/go2.lua").exists())
            assertFalse(installedFile("lib/map").exists())
            assertEquals("state v1", installedFile("lib/state.lua").readText())

            val changed = installedFile("scripts/show.lua")
            changed.writeText("mine")
            assertEquals(listOf(changed.toString()), manager.remove("show"))
            assertEquals("mine", changed.readText())
            // No longer among the scripts that run.
            assertEquals(emptyList(), manager.scriptDirs())
            assertEquals(emptyList(), manager.installed())
            assertFailsWith<ScriptRepositoryException> { manager.remove("show") }
            Unit
        }

    @Test
    fun aNameInTwoRepositoriesNeedsOneChosen() =
        runBlocking {
            publishMain()
            publish(other, mapOf("go2.lua" to "their go2"), "go2.lua" to emptyList())
            val manager = manager()
            manager.addRepository(other)

            val ambiguous = assertFailsWith<ScriptRepositoryException> { manager.install("go2") }
            assertTrue("more than one repository: WarlockFE/scripts, example.com/scripts" in ambiguous.message, ambiguous.message)

            assertEquals("example.com/scripts", manager.install("go2", from = "example.com/scripts").repository.label)
            // Having one, that is the one meant from now on, and the other is not put beside it.
            assertEquals("example.com/scripts", manager.install("go2").repository.label)
            assertFailsWith<ScriptRepositoryException> { manager.install("go2", from = "WarlockFE/scripts") }
            Unit
        }

    @Test
    fun aRepositoryTakenOffTheListKeepsItsScriptsButUpdatesNoMore() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.install("go2")
            manager.removeRepository("WarlockFE/scripts")
            publishMain(go2 = "go2 v2")
            fetched.clear()

            assertTrue(manager.update().single() is ScriptUpdate.Failed)

            assertEquals(emptyList(), fetched)
            assertEquals("go2 v1", installedFile("scripts/go2.lua").readText())
            assertEquals(1, manager.scriptDirs().size)
        }

    @Test
    fun oneUnreadableRepositoryDoesNotHideTheOthers() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.addRepository(other)

            val available = manager.available()

            assertEquals(listOf("go2", "show"), available.scripts.map { it.name })
            assertEquals("About scripts/go2.lua", available.scripts.first().description)
            assertTrue("example.com/scripts could not be read" in available.problems.single())
            assertEquals("go2", manager.install("go2").name)
            assertFailsWith<ScriptRepositoryException> { manager.install("nothing") }
            Unit
        }

    @Test
    fun autoUpdateRunsOnlyWithSomethingToUpdateAndWhenLeftOn() =
        runBlocking {
            publishMain()
            val manager = manager()
            manager.autoUpdate()
            assertEquals(emptyList(), fetched)

            manager.install("go2")
            publishMain(go2 = "go2 v2")
            manager.setAutoUpdates(false)
            fetched.clear()
            manager.autoUpdate()
            assertEquals(emptyList(), fetched)

            manager.setAutoUpdates(true)
            manager.autoUpdate()
            assertEquals("go2 v2", installedFile("scripts/go2.lua").readText())
        }

    @Test
    fun theUsersOwnScriptOfTheSameNameIsFound() {
        val mine = dir.resolve("mine/scripts").createDirectories()
        mine.resolve("Go2.wsl").writeText("mine")
        val dirs = listOf(Path(dir.resolve("absent").toString()), Path(dir.resolve("mine").toString()))

        assertEquals("Go2.wsl", manager().shadowing("go2", dirs)?.name)
        assertEquals(null, manager().shadowing("show", dirs))
    }
}
