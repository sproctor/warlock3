package warlockfe.warlock3.compose.ui.game

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.compose.deleteTestDir
import warlockfe.warlock3.compose.testAppContainer
import warlockfe.warlock3.core.script.ScriptRepositoryManager
import warlockfe.warlock3.core.util.sha256Hex
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What `/script` tells the user, on top of what [ScriptRepositoryManager] does. */
class ScriptCommandsTest {
    private lateinit var dir: java.nio.file.Path
    private lateinit var client: FakeWarlockClient
    private val web = mutableMapOf<String, String>()

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("script-commands-test")
        publish("go2 v1")
    }

    @AfterTest
    fun tearDown() {
        deleteTestDir(dir)
    }

    private fun publish(go2: String) {
        val base = "https://raw.githubusercontent.com/WarlockFE/scripts/HEAD"
        web["$base/scripts/go2.lua"] = go2
        web["$base/warlock-scripts.json"] =
            """
            {"format":1,
             "scripts":[{"file":"scripts/go2.lua","description":"Walks to a room"}],
             "files":{"scripts/go2.lua":{"sha256":"${sha256Hex(go2)}","size":1234567}}}
            """.trimIndent()
    }

    private suspend fun TestScope.commands(): ScriptCommands {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val container = testAppContainer(dir, dispatcher)
        client = FakeWarlockClient(container.windowRegistryFactory.create())
        val manager =
            ScriptRepositoryManager(
                root = Path(dir.resolve("downloads").toString()),
                clientConfigStore = container.clientConfigStore,
                fileSystem = SystemFileSystem,
                fetcher = { url, _ -> web[url]?.encodeToByteArray() ?: throw IOException("HTTP 404 Not Found") },
                ioDispatcher = dispatcher,
            )
        return ScriptCommands(client, manager, container.scriptDirRepository)
    }

    private suspend fun ScriptCommands.output(arguments: String?): List<String> {
        client.printed.clear()
        run(arguments)
        return client.printed.toList()
    }

    @Test
    fun aScriptFromSearchToRemoval() =
        runTest {
            val commands = commands()

            assertEquals(listOf("You haven't downloaded any scripts. See what there is"), commands.output("list"))
            assertEquals(listOf("  go2 - Walks to a room (WarlockFE/scripts) install"), commands.output("search ROOM"))
            assertEquals(listOf("No scripts found."), commands.output("search nothing"))
            assertEquals(
                listOf(
                    "Downloading go2 from WarlockFE/scripts (1.2 MB)...",
                    "Downloaded go2. Run it by its name, like any other script.",
                ),
                // The link that search shows.
                commands.output("install go2 from WarlockFE/scripts"),
            )
            assertEquals(listOf("  go2 - Walks to a room (WarlockFE/scripts) downloaded"), commands.output("search"))
            assertEquals(listOf("Downloaded scripts:", "  go2 - WarlockFE/scripts update remove"), commands.output("list"))
            assertEquals(listOf("Checking for updates...", "Your scripts are up to date."), commands.output("update"))
            publish("go2 v2")
            assertEquals(listOf("Checking for updates...", "Updated go2."), commands.output("update"))
            assertEquals(listOf("Checking for updates...", "go2 is up to date."), commands.output("update go2"))
            assertEquals(listOf("Removed go2."), commands.output("remove go2"))
        }

    @Test
    fun theUsersOwnScriptOfThatNameIsPointedOut() =
        runTest {
            val mine =
                dir
                    .resolve("data/scripts")
                    .createDirectories()
                    .resolve("go2.wsl")
            mine.writeText("mine")

            assertEquals(
                "You have a script of your own with that name, $mine, which is run instead.",
                commands().output("install go2").last(),
            )
        }

    @Test
    fun repositoriesAndAutoUpdate() =
        runTest {
            val commands = commands()

            assertTrue(commands.output("repo add example.com").single().startsWith("\"example.com\" is not the address"))
            assertTrue(commands.output("repo add https://example.com/scripts").single().startsWith("Added example.com/scripts."))
            assertEquals(
                listOf("Script repositories:", "  https://github.com/WarlockFE/scripts", "  https://example.com/scripts"),
                commands.output("repo"),
            )
            assertTrue(commands.output("search").last().startsWith("example.com/scripts could not be read"))
            assertTrue(
                commands
                    .output("repo remove example.com/scripts")
                    .single()
                    .startsWith("Removed example.com/scripts."),
            )

            assertEquals(listOf("Downloaded scripts are updated each time Warlock starts."), commands.output("autoupdate"))
            assertEquals(
                listOf("Downloaded scripts are updated only when you say so, with /script update."),
                commands.output("autoupdate off"),
            )
        }

    @Test
    fun anythingElseExplainsItself() =
        runTest {
            val commands = commands()
            assertEquals("/script list - the scripts you have downloaded", commands.output(null).first())
            assertEquals(listOf("Usage: /script install <name> [from <repository>]"), commands.output("install"))
            assertEquals(listOf("There is no script called nope in your script repositories."), commands.output("install nope"))
        }
}
