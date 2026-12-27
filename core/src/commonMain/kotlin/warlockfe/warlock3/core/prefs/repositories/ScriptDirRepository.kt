package warlockfe.warlock3.core.prefs.repositories

import kotlinx.coroutines.flow.Flow
import kotlinx.io.files.Path
import warlockfe.warlock3.core.prefs.SettingsProblems
import warlockfe.warlock3.core.prefs.dao.ScriptDirDao
import warlockfe.warlock3.core.prefs.models.ScriptDirEntity
import warlockfe.warlock3.core.prefs.persistToDatabase
import warlockfe.warlock3.core.util.WarlockDirs

class ScriptDirRepository(
    private val scriptDirDao: ScriptDirDao,
    private val warlockDirs: WarlockDirs,
    private val settingsProblems: SettingsProblems,
    // The folders of the scripts downloaded from repositories (see ScriptRepositoryManager).
    private val downloadedScriptDirs: () -> List<Path> = { emptyList() },
) {
    fun observeScriptDirs(characterId: String): Flow<List<String>> = scriptDirDao.observeByCharacter(characterId)

    /** Every folder to look for a script in, in order: the user's own before the downloaded ones. */
    suspend fun getMappedScriptDirs(characterId: String): List<Path> = getUserScriptDirs(characterId) + downloadedScriptDirs()

    /** The folders the user keeps scripts in. */
    suspend fun getUserScriptDirs(characterId: String): List<Path> =
        (scriptDirDao.getByCharacterWithGlobal(characterId) + getDefaultDir())
            .toSet()
            .map { Path(it) }

    fun getDefaultDir(): String = Path(warlockDirs.dataDir, "scripts").toString()

    suspend fun save(
        characterId: String,
        path: String,
    ) {
        persistToDatabase(settingsProblems, "your script folders") {
            scriptDirDao.save(
                ScriptDirEntity(characterId = characterId, path = path),
            )
        }
    }

    suspend fun delete(
        characterId: String,
        path: String,
    ) {
        persistToDatabase(settingsProblems, "your script folders") {
            scriptDirDao.delete(
                characterId = characterId,
                path = path,
            )
        }
    }
}
