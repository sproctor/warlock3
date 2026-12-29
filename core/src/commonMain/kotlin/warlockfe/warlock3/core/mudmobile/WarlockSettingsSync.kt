package warlockfe.warlock3.core.mudmobile

import co.touchlab.kermit.Logger
import dev.eav.tomlkt.Toml
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import kotlinx.serialization.Serializable
import warlockfe.warlock3.core.prefs.config.SectionFileWrite
import warlockfe.warlock3.core.util.isListable
import warlockfe.warlock3.core.util.runCatchingCancellable
import warlockfe.warlock3.core.util.sha256Hex

/**
 * Two-way sync of Warlock's per-character settings (the `.toml` files under `characters/`) with the
 * user's MUD Mobile account, so highlights/macros/variables/layout/etc. follow them between machines.
 *
 * Only the `characters/` tree is synced. `client.toml` (which holds the MUD Mobile device token and
 * machine-local paths) and `connections.toml` deliberately stay local.
 *
 * Each file is identified by `hash = sha256_hex(raw bytes)`. The server does per-file compare-and-swap
 * on writes (keyed on a `baseHash`); this class keeps, per file, the **base hash** of the last version
 * it synced (in a local `.warlock-sync-state.toml`) and uses it to classify each file as unchanged,
 * locally-changed (push), remotely-changed (pull), or changed on both sides (a [SyncConflict] the user
 * resolves). Membership (adds/deletes across machines) is reconciled here; the server only does CAS.
 *
 * Pulled files are written straight to disk; the [warlockfe.warlock3.core.prefs.config.CharacterConfigStore]
 * file watcher then reloads them into the live config. The contract is documented in §4.5 of
 * docs/specs/mudmobile-integration.md.
 */
class WarlockSettingsSync(
    private val api: WarlockFilesApi,
    configDirectory: String,
    private val fileSystem: FileSystem,
    // Supplies the current device token (null when the user hasn't connected MUD Mobile).
    private val tokenProvider: suspend () -> String?,
    // Writes a pulled file through CharacterConfigStore so it takes the per-character file lock
    // (serializing with in-app edits) and updates the live in-memory config. When the store doesn't
    // own the path we fall back to a plain direct write. Defaults to always-fallback (used in tests,
    // where there is no store).
    private val writeThroughStore: suspend (Path, String) -> SectionFileWrite = { _, _ -> SectionFileWrite.NOT_A_SECTION },
) {
    private val logger = Logger.withTag("WarlockSettingsSync")
    private val toml =
        Toml {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private val rootDir = Path(configDirectory)
    private val charactersDir = Path(rootDir, "characters")

    // Base-hash snapshot of what we last synced. Lives at the config root (NOT under characters/, so it
    // is never itself a synced file).
    private val statePath = Path(rootDir, ".warlock-sync-state.toml")

    private val mutex = Mutex()
    private val _state = MutableStateFlow(WarlockSyncUiState())
    val state: StateFlow<WarlockSyncUiState> = _state.asStateFlow()

    /**
     * Run a full two-way reconcile. Non-conflicting changes are applied automatically (pushed/pulled/
     * deleted); files changed on both sides are surfaced in [state] as [SyncConflict]s for the user to
     * resolve with [resolveConflict]. A no-op (and no error) when MUD Mobile isn't connected.
     */
    suspend fun sync() {
        mutex.withLock {
            val token = tokenProvider() ?: return
            _state.value = _state.value.copy(status = SyncStatus.Syncing, message = null)
            try {
                runCatchingCancellable { reconcile(token) }
                    .onFailure { e ->
                        logger.e(e) { "settings sync failed" }
                        _state.value = _state.value.copy(message = "Sync failed: ${e.message}")
                    }
            } finally {
                // However it ended, cancellation included: the state outlives whoever asked.
                _state.value = _state.value.copy(status = SyncStatus.Idle)
            }
        }
    }

    /** Apply the user's decision for a single conflicting file, then drop it from the conflict list. */
    suspend fun resolveConflict(
        path: String,
        resolution: ConflictResolution,
    ) {
        mutex.withLock {
            val token = tokenProvider() ?: return
            val conflict = _state.value.conflicts.firstOrNull { it.path == path } ?: return
            val base = readBaseHashes().toMutableMap()
            runCatchingCancellable {
                when (resolution) {
                    ConflictResolution.KEEP_LOCAL -> {
                        if (conflict.localContent != null) {
                            forcePush(token, path, conflict.localContent, base)
                        } else {
                            // Local side deleted the file: delete it remotely too.
                            api.deleteWarlockFile(token, path)
                            base.remove(path)
                        }
                    }

                    // If it can't be done here, the old base makes it a conflict again next sync.
                    ConflictResolution.TAKE_REMOTE -> {
                        if (conflict.remoteContent != null && conflict.remoteHash != null) {
                            if (writeLocal(path, conflict.remoteContent)) {
                                base[path] = conflict.remoteHash
                            } else {
                                _state.value = _state.value.copy(message = summaryMessage(unsaved = 1))
                            }
                        } else {
                            // Remote side deleted the file: delete it locally too.
                            if (deleteLocal(path)) {
                                base.remove(path)
                            } else {
                                _state.value = _state.value.copy(message = summaryMessage(undeleted = 1))
                            }
                        }
                    }
                }
                writeBaseHashes(base)
            }.onFailure { e ->
                logger.e(e) { "resolveConflict failed for $path" }
            }
            _state.value =
                _state.value.copy(conflicts = _state.value.conflicts.filterNot { it.path == path })
        }
    }

    /**
     * Defer all pending conflicts (the "Later" action): drops them from view without resolving. They
     * resurface on the next [sync] because the base hashes are unchanged.
     */
    fun clearConflicts() {
        _state.value = _state.value.copy(conflicts = emptyList())
    }

    // --- reconcile ------------------------------------------------------------------------------

    private suspend fun reconcile(token: String) {
        val base = readBaseHashes().toMutableMap()
        val localFiles = listLocalFiles()
        val local = localFiles.contents // path -> raw bytes
        val localHashes = local.mapValues { sha256Hex(it.value) }

        val remoteList =
            when (val result = api.listWarlockFiles(token)) {
                is ListWarlockFilesResult.Success -> {
                    result.files
                }

                ListWarlockFilesResult.Unauthorized -> {
                    _state.value = _state.value.copy(status = SyncStatus.Idle, message = "MUD Mobile token rejected.")
                    return
                }

                is ListWarlockFilesResult.Error -> {
                    _state.value = _state.value.copy(status = SyncStatus.Idle, message = "Couldn't reach MUD Mobile: ${result.message}")
                    return
                }
            }
        val remoteHashes = remoteList.associate { it.path to it.hash }
        val remoteModified = remoteList.associate { it.path to it.modified }

        val conflicts = mutableListOf<SyncConflict>()
        var pushed = 0
        var pulled = 0
        var deleted = 0
        var unsaved = 0
        var undeleted = 0
        var unread = 0

        val allPaths = (base.keys + localHashes.keys + remoteHashes.keys).sorted()
        for (path in allPaths) {
            // Not a local delete, though it looks like one: we can't tell what is here, so leave both
            // sides alone until we can.
            if (localFiles.isUnreadable(path)) {
                unread++
                continue
            }

            val localHash = localHashes[path]
            val remoteHash = remoteHashes[path]
            val baseHash = base[path]

            // Already identical on both sides (or both gone): just record the agreed hash as the base.
            if (localHash == remoteHash) {
                if (localHash == null) base.remove(path) else base[path] = localHash
                continue
            }

            val localChanged = localHash != baseHash
            val remoteChanged = remoteHash != baseHash

            when {
                localChanged && !remoteChanged -> {
                    // Only local moved: push it (or delete remotely if it's gone locally).
                    if (localHash == null) {
                        if (api.deleteWarlockFile(token, path)) {
                            base.remove(path)
                            deleted++
                        }
                    } else {
                        val content = local.getValue(path).decodeToString()
                        when (val result = api.writeWarlockFile(token, path, content, baseHash, overwrite = false)) {
                            is WriteWarlockFileResult.Success -> {
                                base[path] = result.hash
                                pushed++
                            }

                            is WriteWarlockFileResult.Conflict -> {
                                conflicts += buildConflict(token, path, content, result.currentHash, result.modified)
                            }

                            WriteWarlockFileResult.Unauthorized -> {
                                return
                            }

                            is WriteWarlockFileResult.Error -> {
                                logger.w { "push $path failed: ${result.message}" }
                            }
                        }
                    }
                }

                remoteChanged && !localChanged -> {
                    // Only remote moved: pull it (or delete locally if it's gone remotely).
                    if (remoteHash == null) {
                        // Forgetting a file that is still here would make the next sync take it for a
                        // new one and push it back.
                        if (deleteLocal(path)) {
                            base.remove(path)
                            deleted++
                        } else {
                            undeleted++
                        }
                    } else {
                        when (val result = api.readWarlockFile(token, path)) {
                            is ReadWarlockFileResult.Success -> {
                                // The base is what the file here holds. Recording a version that never
                                // reached the disk would make the next sync take the old copy, or the
                                // lack of one, for a local edit and push it over the remote.
                                if (writeLocal(path, result.content)) {
                                    base[path] = result.hash
                                    pulled++
                                } else {
                                    unsaved++
                                }
                            }

                            ReadWarlockFileResult.NotFound -> {
                                base.remove(path)
                            }

                            ReadWarlockFileResult.Unauthorized -> {
                                return
                            }

                            is ReadWarlockFileResult.Error -> {
                                logger.w { "pull $path failed: ${result.message}" }
                            }
                        }
                    }
                }

                else -> {
                    // Changed on both sides to different content: needs the user.
                    val localContent = local[path]?.decodeToString()
                    val remoteContent = fetchRemoteContent(token, path, remoteHash)
                    conflicts +=
                        SyncConflict(
                            path = path,
                            localContent = localContent,
                            remoteContent = remoteContent,
                            remoteHash = remoteHash,
                            remoteModified = remoteModified[path],
                        )
                }
            }
        }

        writeBaseHashes(base)
        _state.value =
            _state.value.copy(
                status = SyncStatus.Idle,
                conflicts = conflicts,
                message = summaryMessage(pushed, pulled, deleted, conflicts.size, unsaved, undeleted, unread),
            )
    }

    private suspend fun buildConflict(
        token: String,
        path: String,
        localContent: String,
        remoteHash: String?,
        remoteModified: String?,
    ): SyncConflict =
        SyncConflict(
            path = path,
            localContent = localContent,
            remoteContent = fetchRemoteContent(token, path, remoteHash),
            remoteHash = remoteHash,
            remoteModified = remoteModified,
        )

    private suspend fun fetchRemoteContent(
        token: String,
        path: String,
        remoteHash: String?,
    ): String? {
        if (remoteHash == null) return null
        return when (val result = api.readWarlockFile(token, path)) {
            is ReadWarlockFileResult.Success -> result.content
            else -> null
        }
    }

    private suspend fun forcePush(
        token: String,
        path: String,
        content: String,
        base: MutableMap<String, String>,
    ) {
        when (val result = api.writeWarlockFile(token, path, content, baseHash = null, overwrite = true)) {
            is WriteWarlockFileResult.Success -> base[path] = result.hash
            else -> logger.w { "force push $path failed: $result" }
        }
    }

    private fun summaryMessage(
        pushed: Int = 0,
        pulled: Int = 0,
        deleted: Int = 0,
        conflicts: Int = 0,
        unsaved: Int = 0,
        undeleted: Int = 0,
        unread: Int = 0,
    ): String {
        val parts = mutableListOf<String>()
        if (pushed > 0) parts += "$pushed uploaded"
        if (pulled > 0) parts += "$pulled downloaded"
        if (deleted > 0) parts += "$deleted removed"
        if (conflicts > 0) parts += "$conflicts need review"
        if (unsaved > 0) parts += "$unsaved couldn't be saved here"
        if (undeleted > 0) parts += "$undeleted couldn't be removed here"
        if (unread > 0) parts += "$unread couldn't be read here"
        return if (parts.isEmpty()) "Settings up to date." else parts.joinToString(", ")
    }

    // --- local file IO --------------------------------------------------------------------------

    /** What is under characters/, by forward-slash path from the config root. */
    private class LocalFiles(
        /** The bytes of each *.toml file, e.g. "characters/gs4/tholan/highlights.toml". */
        val contents: Map<String, ByteArray>,
        /** The files and directories that are there, but not what is in them. */
        private val unreadable: Set<String>,
    ) {
        /** Whether [path] is missing from [contents] only because we could not look. */
        fun isUnreadable(path: String): Boolean = unreadable.any { path == it || path.startsWith("$it/") }
    }

    private fun listLocalFiles(): LocalFiles {
        val contents = mutableMapOf<String, ByteArray>()
        val unreadable = mutableSetOf<String>()

        fun <T> readOrNote(
            path: Path,
            read: () -> T,
        ): T? =
            runCatching(read)
                .onFailure {
                    logger.w(it) { "couldn't read $path" }
                    unreadable += relativePath(path)
                }.getOrNull()

        fun walk(dir: Path) {
            val entries =
                readOrNote(dir) {
                    if (!isListable(dir)) throw IOException("Can't list $dir")
                    fileSystem.list(dir)
                } ?: return
            for (entry in entries) {
                // Listed but not found is what the entries of a directory we may not search look like.
                val meta =
                    readOrNote(entry) {
                        fileSystem.metadataOrNull(entry) ?: throw IOException("Can't look at $entry")
                    } ?: continue
                if (meta.isDirectory) {
                    walk(entry)
                } else if (entry.name.endsWith(".toml")) {
                    readOrNote(entry) { fileSystem.source(entry).buffered().use { it.readByteArray() } }
                        ?.let { contents[relativePath(entry)] = it }
                }
            }
        }
        if (fileSystem.metadataOrNull(charactersDir) != null) walk(charactersDir)
        return LocalFiles(contents, unreadable)
    }

    private fun relativePath(path: Path): String {
        val full = path.toString()
        val root = rootDir.toString().trimEnd('/', '\\')
        val rel = full.removePrefix(root).trimStart('/', '\\')
        return rel.replace('\\', '/')
    }

    private fun resolveLocal(relativePath: String): Path {
        var path = rootDir
        for (segment in relativePath.split('/')) {
            if (segment.isNotEmpty()) path = Path(path, segment)
        }
        return path
    }

    /** Returns whether [content] reached the disk. A failure is one file's trouble, so it is not thrown. */
    private suspend fun writeLocal(
        relativePath: String,
        content: String,
    ): Boolean {
        val target = resolveLocal(relativePath)
        return runCatchingCancellable {
            // Prefer writing through CharacterConfigStore so the write takes the per-character file lock
            // (blocking concurrent in-app edits) and refreshes the in-memory config.
            when (writeThroughStore(target, content)) {
                SectionFileWrite.WRITTEN -> {
                    true
                }

                SectionFileWrite.FAILED -> {
                    false
                }

                SectionFileWrite.NOT_A_SECTION -> {
                    writeDirectly(target, content)
                    true
                }
            }
        }.getOrElse {
            logger.e(it) { "couldn't write $target" }
            false
        }
    }

    private fun writeDirectly(
        target: Path,
        content: String,
    ) {
        val parent = target.parent
        if (parent != null && fileSystem.metadataOrNull(parent) == null) {
            fileSystem.createDirectories(parent)
        }
        val tmp = Path(parent ?: rootDir, target.name + ".synctmp")
        fileSystem.sink(tmp).buffered().use { it.writeString(content) }
        fileSystem.atomicMove(tmp, target)
    }

    /** Returns whether the file is gone. */
    private fun deleteLocal(relativePath: String): Boolean {
        val target = resolveLocal(relativePath)
        return runCatching {
            if (fileSystem.metadataOrNull(target) != null) fileSystem.delete(target)
        }.onFailure { logger.w(it) { "couldn't delete $target" } }.isSuccess
    }

    // --- base-hash state file -------------------------------------------------------------------

    private fun readBaseHashes(): Map<String, String> {
        if (fileSystem.metadataOrNull(statePath) == null) return emptyMap()
        return runCatching {
            val text =
                fileSystem
                    .source(statePath)
                    .buffered()
                    .use { it.readByteArray() }
                    .decodeToString()
            val element = toml.parseToTomlTable(text)
            toml
                .decodeFromTomlElement(SyncStateFile.serializer(), element)
                .files
                .associate { it.path to it.baseHash }
        }.getOrElse {
            logger.w(it) { "couldn't read sync state; treating as empty" }
            emptyMap()
        }
    }

    private fun writeBaseHashes(hashes: Map<String, String>) {
        runCatching {
            if (fileSystem.metadataOrNull(rootDir) == null) fileSystem.createDirectories(rootDir)
            val file = SyncStateFile(hashes.entries.sortedBy { it.key }.map { SyncStateEntry(it.key, it.value) })
            val text = toml.encodeToString(SyncStateFile.serializer(), file)
            val tmp = Path(rootDir, statePath.name + ".tmp")
            fileSystem.sink(tmp).buffered().use { it.writeString(text) }
            fileSystem.atomicMove(tmp, statePath)
        }.onFailure { logger.e(it) { "couldn't write sync state" } }
    }
}

/** UI-facing sync state. */
data class WarlockSyncUiState(
    val status: SyncStatus = SyncStatus.Idle,
    val message: String? = null,
    val conflicts: List<SyncConflict> = emptyList(),
)

enum class SyncStatus {
    Idle,
    Syncing,
}

/** A single file that changed on both sides; [localContent]/[remoteContent] are null when that side deleted it. */
data class SyncConflict(
    val path: String,
    val localContent: String?,
    val remoteContent: String?,
    val remoteHash: String?,
    val remoteModified: String?,
)

enum class ConflictResolution {
    KEEP_LOCAL,
    TAKE_REMOTE,
}

@Serializable
internal data class SyncStateFile(
    val files: List<SyncStateEntry> = emptyList(),
)

@Serializable
internal data class SyncStateEntry(
    val path: String,
    val baseHash: String,
)
