package warlockfe.warlock3.scripting

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import warlockfe.warlock3.core.client.SendCommandType
import warlockfe.warlock3.core.client.WarlockClient
import warlockfe.warlock3.core.prefs.SettingsProblems
import warlockfe.warlock3.core.prefs.dao.ScriptDirDao
import warlockfe.warlock3.core.prefs.models.ScriptDirEntity
import warlockfe.warlock3.core.prefs.repositories.ScriptDirRepository
import warlockfe.warlock3.core.script.ScriptInstance
import warlockfe.warlock3.core.script.ScriptLaunchResult
import warlockfe.warlock3.core.script.ScriptManager
import warlockfe.warlock3.core.script.ScriptStatus
import warlockfe.warlock3.core.util.WarlockDirs
import warlockfe.warlock3.scripting.wsl.FakeScriptManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Which file a script's name means, among the user's own folders and the downloaded ones. */
class ScriptLookupTest {
    @AfterTest
    fun tearDown() = deleteTestTempPaths()

    /** Finds a script, noting the file rather than running it. */
    private class NotingEngine(
        extension: String,
        private val found: MutableList<Path>,
    ) : WarlockScriptEngine {
        override val extensions = listOf(extension)

        override fun createInstance(
            id: Long,
            name: String,
            file: Path,
            scriptManager: ScriptManager,
        ): ScriptInstance {
            found += file
            return NoScript
        }

        override fun createStringInstance(
            id: Long,
            name: String,
            script: String,
            scriptManager: ScriptManager,
        ): ScriptInstance = NoScript
    }

    private object NoScript : ScriptInstance {
        override val id = 0L
        override val name = ""
        override val status = ScriptStatus.Stopped

        override fun start(
            client: WarlockClient,
            argumentString: String,
            onStop: () -> Unit,
            commandHandler: suspend (String) -> SendCommandType,
        ) = Unit

        override fun stop() = Unit

        override fun suspend() = Unit

        override fun resume() = Unit
    }

    private object NoScriptDirs : ScriptDirDao {
        override fun observeByCharacter(characterId: String): Flow<List<String>> = flowOf(emptyList())

        override suspend fun getByCharacterWithGlobal(characterId: String): List<String> = emptyList()

        override suspend fun getByCharacter(characterId: String): List<String> = emptyList()

        override suspend fun save(scriptDir: ScriptDirEntity) = Unit

        override suspend fun delete(
            characterId: String,
            path: String,
        ) = Unit

        override suspend fun deleteByCharacter(characterId: String) = Unit
    }

    private fun write(file: Path) {
        SystemFileSystem.createDirectories(file.parent!!)
        SystemFileSystem.sink(file).buffered().use { it.writeString("x") }
    }

    @Test
    fun aDownloadedScriptIsFoundAndTheUsersOwnComesFirst() =
        runTest {
            val data = testTempPath("script-lookup")
            val downloads = Path(data, "script-repositories", "WarlockFE-scripts")
            val found = mutableListOf<Path>()
            val repository =
                WarlockScriptEngineRepositoryImpl(
                    engines = listOf(NotingEngine("wsl", found), NotingEngine("lua", found)),
                    fileSystem = SystemFileSystem,
                    scriptDirRepository =
                        ScriptDirRepository(
                            scriptDirDao = NoScriptDirs,
                            warlockDirs = WarlockDirs("", data.toString(), "", ""),
                            settingsProblems = SettingsProblems(""),
                            downloadedScriptDirs = { listOf(downloads) },
                        ),
                )
            val downloaded = Path(downloads, "scripts", "go2.wsl")
            write(downloaded)

            assertIs<ScriptLaunchResult.Success>(repository.getScript("go2", "", FakeScriptManager()))
            assertEquals(downloaded, found.last())

            // Even one in a language that would otherwise be looked for later.
            val mine = Path(data, "scripts", "go2.lua")
            write(mine)
            repository.getScript("go2", "", FakeScriptManager())
            assertEquals(mine, found.last())
        }
}
