package warlockfe.warlock3.scripting

import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import warlockfe.warlock3.core.prefs.repositories.ScriptDirRepository
import warlockfe.warlock3.core.script.ScriptLaunchResult
import warlockfe.warlock3.core.script.ScriptManager
import warlockfe.warlock3.core.script.WarlockScriptEngineRepository
import warlockfe.warlock3.scripting.util.extension
import warlockfe.warlock3.scripting.util.nameWithoutExtension
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.fetchAndIncrement

class WarlockScriptEngineRepositoryImpl(
    private val engines: List<WarlockScriptEngine>,
    private val fileSystem: FileSystem,
    private val scriptDirRepository: ScriptDirRepository,
) : WarlockScriptEngineRepository {
    private val nextId = AtomicLong(0L)

    override suspend fun getScript(
        name: String,
        characterId: String,
        scriptManager: ScriptManager,
    ): ScriptLaunchResult {
        val matchedFiles = mutableListOf<Pair<WarlockScriptEngine, Path>>()
        // Each folder, then its scripts/ subfolder: a clone of a scripts repository keeps its
        // runnable scripts there, beside the libraries in lib/.
        val folders = scriptDirRepository.getMappedScriptDirs(characterId).flatMap { listOf(it, Path(it, "scripts")) }
        // The first folder that has the script wins, whatever language it is in, so the user's own
        // is run rather than a downloaded one.
        for (scriptDir in folders) {
            if (fileSystem.exists(scriptDir)) {
                val files = fileSystem.list(scriptDir)
                for (engine in engines) {
                    files
                        .filter { file ->
                            engine.extensions.any { extension ->
                                file.extension.equals(extension, ignoreCase = true) &&
                                    (
                                        file.nameWithoutExtension.equals(name, ignoreCase = true) ||
                                            file.name.equals(name, ignoreCase = true)
                                    )
                            }
                        }.forEach {
                            matchedFiles.add(engine to it)
                        }
                }
            }
        }
        return if (matchedFiles.isNotEmpty()) {
            // TODO: warn about multiple scripts
//            if (matchedFiles.size > 1) {
//                ScriptLaunchResult.Failure("Found multiple files that could be launched by that command")
//            }
            val entry = matchedFiles.first()
            ScriptLaunchResult.Success(
                entry.first.createInstance(nextId.fetchAndIncrement(), name, entry.second, scriptManager),
            )
        } else {
            ScriptLaunchResult.Failure("Could not find a script with that name")
        }
    }

    override suspend fun getScript(
        file: Path,
        scriptManager: ScriptManager,
    ): ScriptLaunchResult {
        return if (fileSystem.exists(file)) {
            val engine =
                getEngineForExtension(file.extension)
                    ?: return ScriptLaunchResult.Failure("Unsupported file extension - ${file.extension}")
            ScriptLaunchResult.Success(engine.createInstance(nextId.fetchAndIncrement(), file.name, file, scriptManager))
        } else {
            ScriptLaunchResult.Failure("Could not find a script with that name")
        }
    }

    override suspend fun getScriptFromContents(
        name: String,
        contents: String,
        extension: String,
        scriptManager: ScriptManager,
    ): ScriptLaunchResult {
        val engine =
            getEngineForExtension(extension)
                ?: return ScriptLaunchResult.Failure("Unsupported script language - $extension")
        return ScriptLaunchResult.Success(
            engine.createStringInstance(nextId.fetchAndIncrement(), name, contents, scriptManager),
        )
    }

    private fun getEngineForExtension(extension: String): WarlockScriptEngine? {
        for (engine in engines) {
            if (engine.extensions.any { extension.equals(it, ignoreCase = true) }) {
                return engine
            }
        }
        return null
    }

    override fun supportsExtension(extension: String): Boolean = getEngineForExtension(extension) != null
}
