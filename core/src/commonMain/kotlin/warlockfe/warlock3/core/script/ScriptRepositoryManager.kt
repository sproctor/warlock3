package warlockfe.warlock3.core.script

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import warlockfe.warlock3.core.prefs.config.ClientConfig
import warlockfe.warlock3.core.prefs.config.ClientConfigStore
import warlockfe.warlock3.core.prefs.config.ensureParentDir
import warlockfe.warlock3.core.prefs.config.entryNames
import warlockfe.warlock3.core.prefs.config.readTextOrNullIfAbsent
import warlockfe.warlock3.core.prefs.config.withFileLock
import warlockfe.warlock3.core.prefs.config.writeTextAtomically
import warlockfe.warlock3.core.util.runCatchingCancellable
import warlockfe.warlock3.core.util.sha256Hex
import kotlin.uuid.Uuid

/** A script a repository offers. */
data class AvailableScript(
    val name: String,
    val description: String,
    val repository: ScriptRepository,
)

/** What the repositories offer, with a message for each that could not be read. */
data class AvailableScripts(
    val scripts: List<AvailableScript>,
    val problems: List<String>,
)

/** A script that has been downloaded, and where from. */
data class DownloadedScript(
    val name: String,
    val repository: ScriptRepository,
)

/** A script that was just downloaded; [keptChanges] are the user's own versions of files it replaced. */
data class ScriptInstall(
    val name: String,
    val repository: ScriptRepository,
    val keptChanges: List<String>,
)

/** What came of updating one script. */
sealed interface ScriptUpdate {
    val name: String

    data class Updated(
        override val name: String,
    ) : ScriptUpdate

    data class UpToDate(
        override val name: String,
    ) : ScriptUpdate

    data class Failed(
        override val name: String,
        val reason: String,
    ) : ScriptUpdate
}

/**
 * Downloads scripts from the user's list of repositories, and keeps them up to date.
 *
 * The list, and whether to update by itself, are in `client.toml`. The scripts are kept in [root], in
 * a folder for each repository laid out as the repository is, so a script finds its libraries beside
 * it as it would in a clone, and nothing of the user's own is ever in the way. `installed.json` there
 * records which scripts the user asked for and the hash of each file as it was downloaded, which is
 * how a file the user has since edited is told apart: an update leaves such a script alone.
 *
 * A script is changed all at once: everything new is downloaded and checked against the index first,
 * so a download that fails part way leaves the script as it was.
 */
class ScriptRepositoryManager(
    private val root: Path,
    private val clientConfigStore: ClientConfigStore,
    private val fileSystem: FileSystem,
    private val fetcher: ScriptRepositoryFetcher,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val logger = Logger.withTag("ScriptRepositoryManager")

    // One change to the downloaded scripts at a time. Another Warlock is kept out by the file lock,
    // which only the last step, the one that changes anything, holds.
    private val mutex = Mutex()

    private val recordFile = Path(root, "installed.json")

    // --- The list of repositories ---

    fun repositories(): List<ScriptRepository> = clientConfigStore.currentClient().repositories()

    fun observeRepositories(): Flow<List<ScriptRepository>> =
        clientConfigStore.observeClient().map { it.repositories() }.distinctUntilChanged()

    /** Adds the repository [address] names to the end of the list, unless it is there already. */
    suspend fun addRepository(address: String): ScriptRepository {
        val repository = ScriptRepository.parse(address)
        changeRepositories { if (repository in it) it else it + repository }
        return repository
    }

    /** Takes a repository off the list, by its address or label. Its scripts stay, but are no longer updated. */
    suspend fun removeRepository(address: String): ScriptRepository {
        val repository = findRepository(address)
        changeRepositories { it - repository }
        return repository
    }

    /** The repository in the list that [address] names. */
    fun findRepository(address: String): ScriptRepository =
        repositories().find { it.label.equals(address, ignoreCase = true) || it.url.equals(address, ignoreCase = true) }
            ?: runCatching { ScriptRepository.parse(address) }.getOrNull()?.let { named -> repositories().find { it == named } }
            ?: throw ScriptRepositoryException("$address is not one of your script repositories.")

    fun autoUpdates(): Boolean = clientConfigStore.currentClient().autoUpdateScripts

    fun observeAutoUpdates(): Flow<Boolean> = clientConfigStore.observeClient().map { it.autoUpdateScripts }.distinctUntilChanged()

    suspend fun setAutoUpdates(value: Boolean) {
        clientConfigStore.mutateClient { it.copy(autoUpdateScripts = value) }
    }

    private suspend fun changeRepositories(change: (List<ScriptRepository>) -> List<ScriptRepository>) {
        clientConfigStore.mutateClient { config ->
            config.copy(scriptRepositories = change(config.repositories()).map { it.url })
        }
    }

    // An address edited by hand into something that is not one is passed over.
    private fun ClientConfig.repositories(): List<ScriptRepository> =
        (scriptRepositories ?: listOf(ScriptRepository.DEFAULT_URL))
            .mapNotNull { url ->
                try {
                    ScriptRepository.parse(url)
                } catch (e: ScriptRepositoryException) {
                    logger.w { "Ignoring a script repository in client.toml: ${e.message}" }
                    null
                }
            }.distinct()

    // --- The scripts ---

    /** The folders scripts have been downloaded into, to look for scripts in after the user's own. */
    fun scriptDirs(): List<Path> =
        try {
            readRecord().repositories.keys.map { Path(root, it) }
        } catch (e: ScriptRepositoryException) {
            logger.w { e.message }
            emptyList()
        }

    /** The scripts the user has downloaded, by name. */
    fun installed(): List<DownloadedScript> =
        readRecord()
            .repositories.values
            .flatMap { recorded ->
                val repository = ScriptRepository.parse(recorded.url)
                recorded.scripts.keys.map { DownloadedScript(it, repository) }
            }.sortedBy { it.name.lowercase() }

    /** Everything the repositories offer. */
    suspend fun available(): AvailableScripts =
        withContext(ioDispatcher) {
            val problems = mutableListOf<String>()
            val scripts =
                repositories().flatMap { repository ->
                    try {
                        fetchIndex(repository).scripts.map { AvailableScript(it.name, it.description, repository) }
                    } catch (e: ScriptRepositoryException) {
                        problems += e.message
                        emptyList()
                    }
                }
            AvailableScripts(scripts.sortedBy { it.name.lowercase() }, problems)
        }

    /**
     * Downloads the script called [name], from the repository [from] names or whichever one has it,
     * telling [onDownload] how many bytes there are to fetch before starting on them.
     *
     * A script already downloaded is put back as its repository has it: files the user has changed
     * are replaced, with their version kept beside as `.bak`.
     */
    suspend fun install(
        name: String,
        from: String? = null,
        onDownload: suspend (repository: ScriptRepository, bytes: Long) -> Unit = { _, _ -> },
    ): ScriptInstall =
        changing {
            val existing = installed().find { it.name.equals(name, ignoreCase = true) }
            val named = from?.let { findRepository(it) }
            if (existing != null && named != null && existing.repository != named) {
                throw ScriptRepositoryException(
                    "You already have ${existing.name} from ${existing.repository.label}. Remove it first to have the one from ${named.label}.",
                )
            }
            val (repository, index) = findOffer(name, named ?: existing?.repository)
            val script = index.scripts.first { it.name.equals(name, ignoreCase = true) }
            val change = planChange(repository, index, script)
            if (change.files.isNotEmpty()) onDownload(repository, change.files.values.sumOf { it.size })
            ScriptInstall(script.name, repository, download(change))
        }

    /** Updates the scripts called [names], or every one the user has when that is empty. */
    suspend fun update(names: List<String> = emptyList()): List<ScriptUpdate> =
        changing {
            val installed = installed()
            val wanted =
                if (names.isEmpty()) {
                    installed.map { it.name to it.repository }
                } else {
                    names.map { name ->
                        installed.find { it.name.equals(name, ignoreCase = true) }?.let { it.name to it.repository } ?: (name to null)
                    }
                }
            val indexes = mutableMapOf<ScriptRepository, Result<ScriptIndex>>()
            wanted.map { (name, repository) ->
                try {
                    if (repository == null) throw ScriptRepositoryException("you haven't downloaded a script called $name")
                    if (repository !in repositories()) {
                        throw ScriptRepositoryException("${repository.label} is no longer one of your script repositories")
                    }
                    val index =
                        indexes
                            .getOrPut(repository) {
                                try {
                                    Result.success(fetchIndex(repository))
                                } catch (e: ScriptRepositoryException) {
                                    Result.failure(e)
                                }
                            }.getOrThrow()
                    updateOne(name, repository, index)
                } catch (e: ScriptRepositoryException) {
                    ScriptUpdate.Failed(name, e.message)
                }
            }
        }

    /** Updates everything, when the user has any scripts to update and has not turned it off. */
    suspend fun autoUpdate() {
        try {
            if (!autoUpdates() || scriptDirs().isEmpty()) return
            update().forEach { result ->
                when (result) {
                    is ScriptUpdate.Updated -> logger.i { "Updated the script ${result.name}" }
                    is ScriptUpdate.UpToDate -> logger.d { "The script ${result.name} is up to date" }
                    is ScriptUpdate.Failed -> logger.w { "Could not update the script ${result.name}: ${result.reason}" }
                }
            }
        } catch (e: ScriptRepositoryException) {
            logger.w { "Could not update the downloaded scripts: ${e.message}" }
        }
    }

    /**
     * Removes a downloaded script and the files only it needed, returning the ones left where they
     * are because the user has changed them.
     */
    suspend fun remove(name: String): List<String> =
        changing {
            val kept = mutableListOf<String>()
            locked {
                val record = readRecord()
                val (directory, repository) =
                    record.repositories.entries.find { (_, repository) -> repository.scriptNamed(name) != null }
                        ?: throw ScriptRepositoryException("You haven't downloaded a script called $name.")
                val scripts = repository.scripts - repository.scriptNamed(name)!!
                kept += deleteUnused(Path(root, directory), repository, scripts)
                write(record.with(directory, repository.copy(scripts = scripts, files = repository.files.neededBy(scripts))))
            }
            kept
        }

    /** The script in the user's own folders, [dirs], that runs in place of a downloaded one called [name]. */
    fun shadowing(
        name: String,
        dirs: List<Path>,
    ): Path? =
        dirs
            .flatMap { dir -> listOf(dir, Path(dir, "scripts")) }
            .firstNotNullOfOrNull { dir ->
                fileSystem
                    .entryNames(dir)
                    .find { '.' in it && it.substringBeforeLast('.').equals(name, ignoreCase = true) }
                    ?.let { Path(dir, it) }
            }

    // --- How it is done ---

    private suspend fun <T> changing(block: suspend () -> T): T =
        withContext(ioDispatcher) {
            mutex.withLock {
                try {
                    block()
                } catch (e: IOException) {
                    logger.w(e) { "Could not change the downloaded scripts" }
                    throw ScriptRepositoryException("The scripts in $root could not be changed: ${e.reason()}")
                }
            }
        }

    private suspend fun findOffer(
        name: String,
        from: ScriptRepository?,
    ): Pair<ScriptRepository, ScriptIndex> {
        val problems = mutableListOf<String>()
        val offers =
            (if (from != null) listOf(from) else repositories()).mapNotNull { repository ->
                try {
                    (repository to fetchIndex(repository)).takeIf { (_, index) ->
                        index.scripts.any { it.name.equals(name, ignoreCase = true) }
                    }
                } catch (e: ScriptRepositoryException) {
                    problems += e.message
                    null
                }
            }
        return when (offers.size) {
            1 -> {
                offers.single()
            }

            0 -> {
                val where = from?.label ?: "your script repositories"
                throw ScriptRepositoryException((listOf("There is no script called $name in $where.") + problems).joinToString("\n"))
            }

            else -> {
                throw ScriptRepositoryException(
                    "$name is in more than one repository: ${offers.joinToString { it.first.label }}. Say which to download it from.",
                )
            }
        }
    }

    private suspend fun updateOne(
        name: String,
        repository: ScriptRepository,
        index: ScriptIndex,
    ): ScriptUpdate {
        val script =
            index.scripts.find { it.name.equals(name, ignoreCase = true) }
                ?: throw ScriptRepositoryException("${repository.label} no longer has it")
        if (hasLatest(repository, index, script)) return ScriptUpdate.UpToDate(name)
        val change = planChange(repository, index, script)
        if (change.edited.isNotEmpty()) {
            throw ScriptRepositoryException("you have changed ${change.edited.joinToString()}; install it again to replace your changes")
        }
        download(change)
        return ScriptUpdate.Updated(name)
    }

    private suspend fun fetchIndex(repository: ScriptRepository): ScriptIndex {
        val url = repository.fileUrl(ScriptIndex.FILE_NAME)
        val bytes =
            runCatchingCancellable { fetcher.fetch(url, MAX_INDEX_BYTES) }.getOrElse { e ->
                logger.w(e) { "Could not fetch $url" }
                throw ScriptRepositoryException("${repository.label} could not be read: no index at $url (${e.reason()})")
            }
        return try {
            ScriptIndex.parse(bytes.decodeToString())
        } catch (e: ScriptRepositoryException) {
            throw ScriptRepositoryException("${repository.label} could not be read: ${e.message}")
        }
    }

    /**
     * What it takes to have [script] as [repository] has it.
     *
     * @property files the ones that are missing or different on disk.
     * @property edited those of [files] that differ because the user changed them.
     */
    private class Change(
        val repository: ScriptRepository,
        val script: IndexedScript,
        val hashes: Map<String, String>,
        val files: Map<String, IndexedFile>,
        val edited: List<String>,
    )

    // Whether nothing has changed in the repository since the script was downloaded. Goes by the
    // record rather than reading every file, which for a script with maps is a lot of them.
    private fun hasLatest(
        repository: ScriptRepository,
        index: ScriptIndex,
        script: IndexedScript,
    ): Boolean {
        val recorded = readRecord().repositories[repository.directoryName] ?: return false
        val dir = Path(root, repository.directoryName)
        return recorded.scripts[script.name] == InstalledScript(script.allFiles.sorted()) &&
            script.allFiles.all { path ->
                recorded.files[path] == index.files.getValue(path).sha256 && fileSystem.exists(Path(dir, path))
            }
    }

    private fun planChange(
        repository: ScriptRepository,
        index: ScriptIndex,
        script: IndexedScript,
    ): Change {
        val dir = Path(root, repository.directoryName)
        val recorded = readRecord().repositories[repository.directoryName]
        val wanted = script.allFiles.associateWith { index.files.getValue(it) }
        val files = mutableMapOf<String, IndexedFile>()
        val edited = mutableListOf<String>()
        wanted.forEach { (path, file) ->
            val onDisk = hashOnDisk(Path(dir, path))
            if (onDisk != file.sha256) {
                files[path] = file
                if (onDisk != null && onDisk != recorded?.files?.get(path)) edited += path
            }
        }
        val total = files.values.sumOf { it.size }
        if (total > MAX_SCRIPT_BYTES) throw ScriptRepositoryException("${script.name} is too big to download (${total / 1_000_000} MB)")
        return Change(
            repository = repository,
            script = script,
            hashes = wanted.mapValues { it.value.sha256 },
            files = files,
            edited = edited,
        )
    }

    /** Fetches [change]'s files, then puts them in place, returning the backups of the user's versions. */
    private suspend fun download(change: Change): List<String> {
        val dir = Path(root, change.repository.directoryName)
        val staging = Path(root, STAGING_PREFIX + Uuid.random())
        val staged =
            change.files.keys
                .withIndex()
                .associate { (i, path) -> path to Path(staging, i.toString()) }
        val backups = mutableListOf<String>()
        try {
            fileSystem.createDirectories(staging)
            change.files.forEach { (path, file) ->
                val bytes = fetchFile(change.repository, path)
                if (sha256Hex(bytes) != file.sha256) {
                    throw ScriptRepositoryException(
                        "$path in ${change.repository.label} is not the file its index describes. " +
                            "The repository may have just been updated; try again in a few minutes.",
                    )
                }
                fileSystem.sink(staged.getValue(path)).buffered().use { it.write(bytes) }
            }
            locked {
                // Read again: another Warlock may have changed it while this one was downloading.
                val record = readRecord()
                staged.forEach { (path, file) ->
                    val target = Path(dir, path)
                    fileSystem.ensureParentDir(target)
                    if (path in change.edited) {
                        val backup = Path("$target.bak")
                        fileSystem.atomicMove(target, backup)
                        backups += backup.toString()
                    }
                    fileSystem.atomicMove(file, target)
                }
                val directory = change.repository.directoryName
                val before = record.repositories[directory] ?: InstalledRepository(change.repository.url)
                val scripts = before.scripts + (change.script.name to InstalledScript(change.script.allFiles.sorted()))
                deleteUnused(dir, before, scripts)
                val files = (before.files + change.hashes).neededBy(scripts)
                write(record.with(directory, InstalledRepository(change.repository.url, scripts, files)))
            }
        } finally {
            staged.values.forEach { fileSystem.delete(it, mustExist = false) }
            fileSystem.delete(staging, mustExist = false)
        }
        return backups
    }

    private suspend fun fetchFile(
        repository: ScriptRepository,
        path: String,
    ): ByteArray =
        runCatchingCancellable { fetcher.fetch(repository.fileUrl(path), MAX_FILE_BYTES) }.getOrElse { e ->
            logger.w(e) { "Could not fetch ${repository.fileUrl(path)}" }
            throw ScriptRepositoryException("$path could not be downloaded from ${repository.label} (${e.reason()})")
        }

    /** Deletes the files of [before] that none of [scripts] needs, except ones the user changed, which are returned. */
    private fun deleteUnused(
        dir: Path,
        before: InstalledRepository,
        scripts: Map<String, InstalledScript>,
    ): List<String> {
        val kept = mutableListOf<String>()
        (before.files.keys - before.files.neededBy(scripts).keys).forEach { path ->
            val file = Path(dir, path)
            val onDisk = hashOnDisk(file) ?: return@forEach
            if (onDisk == before.files[path]) {
                fileSystem.delete(file)
                deleteEmptyFolders(file.parent, dir)
            } else {
                kept += file.toString()
            }
        }
        return kept
    }

    private fun deleteEmptyFolders(
        from: Path?,
        top: Path,
    ) {
        var folder = from
        while (folder != null && fileSystem.list(folder).isEmpty()) {
            fileSystem.delete(folder)
            if (folder == top) return
            folder = folder.parent
        }
    }

    private fun hashOnDisk(file: Path): String? {
        if (fileSystem.metadataOrNull(file)?.isRegularFile != true) return null
        return sha256Hex(fileSystem.source(file).buffered().use { it.readByteArray() })
    }

    /** Runs [block] with other Warlocks kept from changing the scripts, passing on what it throws. */
    private fun locked(block: () -> Unit) {
        withFileLock(Path(root, "installed.lock"), block)
    }

    private fun readRecord(): InstalledScripts =
        try {
            fileSystem
                .readTextOrNullIfAbsent(
                    recordFile,
                    failOnUnreadable = true,
                )?.let { json.decodeFromString(InstalledScripts.serializer(), it) }
                ?: InstalledScripts()
        } catch (e: SerializationException) {
            throw ScriptRepositoryException(
                "The list of downloaded scripts, $recordFile, is damaged: ${e.message?.lineSequence()?.first()}",
            )
        } catch (e: IOException) {
            throw ScriptRepositoryException("The list of downloaded scripts, $recordFile, could not be read: ${e.reason()}")
        }

    private fun write(record: InstalledScripts) {
        fileSystem.ensureParentDir(recordFile)
        fileSystem.writeTextAtomically(recordFile, json.encodeToString(InstalledScripts.serializer(), record))
    }

    private fun Throwable.reason(): String = message ?: this::class.simpleName.orEmpty()

    /** `installed.json`: the repositories scripts have been downloaded from, by the name of their folder. */
    @Serializable
    private data class InstalledScripts(
        val repositories: Map<String, InstalledRepository> = emptyMap(),
    ) {
        fun with(
            directory: String,
            repository: InstalledRepository,
        ): InstalledScripts =
            copy(repositories = if (repository.scripts.isEmpty()) repositories - directory else repositories + (directory to repository))
    }

    /** The hashes are the repository's rather than each script's, since scripts share libraries. */
    @Serializable
    private data class InstalledRepository(
        val url: String,
        val scripts: Map<String, InstalledScript> = emptyMap(),
        val files: Map<String, String> = emptyMap(),
    ) {
        fun scriptNamed(name: String): String? = scripts.keys.find { it.equals(name, ignoreCase = true) }
    }

    @Serializable
    private data class InstalledScript(
        val files: List<String>,
    )

    private fun Map<String, String>.neededBy(scripts: Map<String, InstalledScript>): Map<String, String> {
        val needed = scripts.values.flatMapTo(mutableSetOf()) { it.files }
        return filterKeys { it in needed }
    }

    companion object {
        /** The folder in the data directory that downloaded scripts are kept in. */
        const val DIRECTORY = "script-repositories"

        private const val STAGING_PREFIX = "downloading-"
        private const val MAX_INDEX_BYTES = 4 * 1024 * 1024
        private const val MAX_FILE_BYTES = 16 * 1024 * 1024
        private const val MAX_SCRIPT_BYTES = 256L * 1024 * 1024
        private val json =
            Json {
                ignoreUnknownKeys = true
                prettyPrint = true
            }
    }
}
