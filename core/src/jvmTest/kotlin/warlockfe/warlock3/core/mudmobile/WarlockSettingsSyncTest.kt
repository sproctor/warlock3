package warlockfe.warlock3.core.mudmobile

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import org.junit.Assume.assumeTrue
import org.junit.Test
import warlockfe.warlock3.core.prefs.config.CharacterConfigStore
import warlockfe.warlock3.core.prefs.config.breakWrites
import warlockfe.warlock3.core.prefs.config.mendWrites
import warlockfe.warlock3.core.util.bestEffort
import warlockfe.warlock3.core.util.sha256Hex
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WarlockSettingsSyncTest {
    private val fs = SystemFileSystem
    private val root = Path(Files.createTempDirectory("sync-test").toAbsolutePath().toString())
    private val api = FakeFilesApi()
    private val sync =
        WarlockSettingsSync(
            api = api,
            configDirectory = root.toString(),
            fileSystem = fs,
            tokenProvider = { "wlk_test" },
        )

    private val highlightsPath = "characters/gs4/tholan/highlights.toml"

    @AfterTest
    fun cleanup() {
        bestEffort("delete the test directory") {
            Files
                .walk(
                    java.nio.file.Path
                        .of(root.toString()),
                ).sorted(Comparator.reverseOrder())
                .forEach { Files.deleteIfExists(it) }
        }
    }

    @Test
    fun `pushes a new local file to the remote`() =
        runBlocking {
            writeLocal(highlightsPath, "highlights = []\n")

            sync.sync()

            assertEquals(SyncStatus.Idle, sync.state.value.status)
            assertTrue(
                sync.state.value.conflicts
                    .isEmpty(),
            )
            assertEquals("highlights = []\n", api.files[highlightsPath]?.content)
        }

    @Test
    fun `pulls a remote-only file to disk`() =
        runBlocking {
            api.put(highlightsPath, "highlights = [\"remote\"]\n")

            sync.sync()

            assertEquals("highlights = [\"remote\"]\n", readLocal(highlightsPath))
        }

    @Test
    fun `second sync with no changes is a no-op`() =
        runBlocking {
            writeLocal(highlightsPath, "highlights = []\n")
            sync.sync()
            val writesAfterFirst = api.writeCount

            sync.sync()

            assertEquals(writesAfterFirst, api.writeCount, "no extra writes on a clean re-sync")
            assertEquals("Settings up to date.", sync.state.value.message)
        }

    @Test
    fun `divergent edits on both sides produce a conflict`() =
        runBlocking {
            // First sync establishes a shared base.
            writeLocal(highlightsPath, "base\n")
            sync.sync()
            // Now both sides edit to different content.
            writeLocal(highlightsPath, "local-edit\n")
            api.put(highlightsPath, "remote-edit\n")

            sync.sync()

            val conflicts = sync.state.value.conflicts
            assertEquals(1, conflicts.size)
            assertEquals("local-edit\n", conflicts[0].localContent)
            assertEquals("remote-edit\n", conflicts[0].remoteContent)
        }

    @Test
    fun `resolving keep-local overwrites the remote`() =
        runBlocking {
            writeLocal(highlightsPath, "base\n")
            sync.sync()
            writeLocal(highlightsPath, "local-edit\n")
            api.put(highlightsPath, "remote-edit\n")
            sync.sync()

            sync.resolveConflict(highlightsPath, ConflictResolution.KEEP_LOCAL)

            assertEquals("local-edit\n", api.files[highlightsPath]?.content)
            assertTrue(
                sync.state.value.conflicts
                    .isEmpty(),
            )
        }

    @Test
    fun `resolving take-remote overwrites the local file`() =
        runBlocking {
            writeLocal(highlightsPath, "base\n")
            sync.sync()
            writeLocal(highlightsPath, "local-edit\n")
            api.put(highlightsPath, "remote-edit\n")
            sync.sync()

            sync.resolveConflict(highlightsPath, ConflictResolution.TAKE_REMOTE)

            assertEquals("remote-edit\n", readLocal(highlightsPath))
            assertTrue(
                sync.state.value.conflicts
                    .isEmpty(),
            )
        }

    @Test
    fun `a remote deletion removes the local file`() =
        runBlocking {
            writeLocal(highlightsPath, "base\n")
            sync.sync() // base established, remote now has it
            api.deleteWarlockFile("wlk_test", highlightsPath) // deleted remotely

            sync.sync()

            assertNull(readLocal(highlightsPath))
        }

    @Test
    fun `pull writes through the config store and updates in-memory config`() =
        runBlocking {
            val store = characterStore()
            val syncWithStore = syncThrough(store)
            api.put("characters/gs4/tholan/variables.toml", "[variables]\nfoo = \"bar\"\n")

            syncWithStore.sync()

            assertEquals("bar", store.current("gs4:tholan").variables["foo"])
        }

    @Test
    fun `cancelling a sync is not reported as a failure`() =
        runBlocking {
            val reached = api.hangOnNextCall()
            val job = launch { sync.sync() }
            reached.await()
            assertEquals(SyncStatus.Syncing, sync.state.value.status)

            job.cancelAndJoin()

            // Nor may it leave the shared state claiming a sync is still running.
            assertEquals(SyncStatus.Idle, sync.state.value.status)
            assertNull(sync.state.value.message)
        }

    @Test
    fun `cancelling a resolution keeps the conflict`() =
        runBlocking {
            writeLocal(highlightsPath, "base\n")
            sync.sync()
            writeLocal(highlightsPath, "local-edit\n")
            api.put(highlightsPath, "remote-edit\n")
            sync.sync()

            val reached = api.hangOnNextCall()
            val job = launch { sync.resolveConflict(highlightsPath, ConflictResolution.KEEP_LOCAL) }
            reached.await()
            job.cancelAndJoin()

            assertEquals(
                listOf(highlightsPath),
                sync.state.value.conflicts
                    .map { it.path },
            )
        }

    @Test
    fun `a pull that cannot be saved is tried again, not answered with the older copy`() =
        runBlocking {
            val store = characterStore()
            val syncWithStore = syncThrough(store)
            writeLocal(variablesPath, variables("old"))
            syncWithStore.sync()
            api.put(variablesPath, variables("new"))
            breakWrites(localPath(variablesPath))

            syncWithStore.sync()
            assertEquals("1 couldn't be saved here", syncWithStore.state.value.message)
            syncWithStore.sync()

            assertEquals(variables("new"), api.files[variablesPath]?.content)
            assertEquals(variables("old"), readLocal(variablesPath))

            mendWrites(localPath(variablesPath))
            syncWithStore.sync()

            assertEquals(variables("new"), readLocal(variablesPath))
            assertEquals("new", store.current("gs4:tholan").variables["foo"])
            assertEquals("1 downloaded", syncWithStore.state.value.message)
        }

    @Test
    fun `a new remote file that cannot be saved is not deleted from the remote`() =
        runBlocking {
            val syncWithStore = syncThrough(characterStore())
            api.put(variablesPath, variables("new"))
            breakWrites(localPath(variablesPath))

            syncWithStore.sync()
            syncWithStore.sync()

            assertEquals(variables("new"), api.files[variablesPath]?.content)

            mendWrites(localPath(variablesPath))
            syncWithStore.sync()

            assertEquals(variables("new"), readLocal(variablesPath))
        }

    @Test
    fun `an edit made after a pull that could not be saved is a conflict`() =
        runBlocking {
            val syncWithStore = syncThrough(characterStore())
            writeLocal(variablesPath, variables("old"))
            syncWithStore.sync()
            api.put(variablesPath, variables("new"))
            breakWrites(localPath(variablesPath))
            syncWithStore.sync()

            writeLocal(variablesPath, variables("edited"))
            syncWithStore.sync()

            assertEquals(variables("new"), api.files[variablesPath]?.content)
            assertEquals(
                listOf(variablesPath),
                syncWithStore.state.value.conflicts
                    .map { it.path },
            )
        }

    @Test
    fun `a file that cannot be saved does not stop the others`() =
        runBlocking {
            val syncWithStore = syncThrough(characterStore())
            // Sorted before the other one, so it is tried first. Its folder can't be made at all.
            val blocked = "characters/dr/tholan/variables.toml"
            writeLocal("characters/dr", "in the way")
            api.put(blocked, variables("blocked"))
            api.put(variablesPath, variables("new"))

            syncWithStore.sync()

            assertEquals(variables("new"), readLocal(variablesPath))
            assertEquals("1 downloaded, 1 couldn't be saved here", syncWithStore.state.value.message)

            syncWithStore.sync()

            assertEquals(variables("blocked"), api.files[blocked]?.content)
        }

    @Test
    fun `a file the store does not own is retried too, and does not stop the others`() =
        runBlocking {
            val blocked = "characters/gs4/tholan/another.toml"
            writeLocal(blocked, "old\n")
            sync.sync()
            api.put(blocked, "new\n")
            api.put(highlightsPath, "highlights = []\n")
            val inTheWay = java.io.File("${localPath(blocked)}.synctmp")
            check(inTheWay.mkdirs())

            sync.sync()

            assertEquals("highlights = []\n", readLocal(highlightsPath))
            assertEquals("1 downloaded, 1 couldn't be saved here", sync.state.value.message)

            sync.sync()

            assertEquals("new\n", api.files[blocked]?.content)

            check(inTheWay.delete())
            sync.sync()

            assertEquals("new\n", readLocal(blocked))
        }

    @Test
    fun `taking a remote file that cannot be saved leaves the conflict for the next sync`() =
        runBlocking {
            val syncWithStore = syncThrough(characterStore())
            writeLocal(variablesPath, variables("old"))
            syncWithStore.sync()
            writeLocal(variablesPath, variables("edited"))
            api.put(variablesPath, variables("new"))
            syncWithStore.sync()
            breakWrites(localPath(variablesPath))

            syncWithStore.resolveConflict(variablesPath, ConflictResolution.TAKE_REMOTE)
            assertEquals("1 couldn't be saved here", syncWithStore.state.value.message)
            syncWithStore.sync()

            assertEquals(variables("new"), api.files[variablesPath]?.content)
            assertEquals(
                listOf(variablesPath),
                syncWithStore.state.value.conflicts
                    .map { it.path },
            )
        }

    @Test
    fun `a remote deletion that cannot be made here is tried again, not undone`() =
        runBlocking {
            writeLocal(highlightsPath, "base\n")
            sync.sync()
            api.deleteWarlockFile("wlk_test", highlightsPath)

            withDeletesBlocked(highlightsPath) {
                sync.sync()
                assertEquals("1 couldn't be removed here", sync.state.value.message)
                sync.sync()
            }

            assertNull(api.files[highlightsPath])
            assertEquals("base\n", readLocal(highlightsPath))

            sync.sync()

            assertNull(readLocal(highlightsPath))
            assertEquals("1 removed", sync.state.value.message)
        }

    @Test
    fun `taking a remote deletion that cannot be made here leaves the conflict for the next sync`() =
        runBlocking {
            writeLocal(highlightsPath, "base\n")
            sync.sync()
            writeLocal(highlightsPath, "local-edit\n")
            api.deleteWarlockFile("wlk_test", highlightsPath)
            sync.sync()

            withDeletesBlocked(highlightsPath) {
                sync.resolveConflict(highlightsPath, ConflictResolution.TAKE_REMOTE)
                assertEquals("1 couldn't be removed here", sync.state.value.message)
                sync.sync()
            }

            assertNull(api.files[highlightsPath])
            assertEquals(
                listOf(highlightsPath),
                sync.state.value.conflicts
                    .map { it.path },
            )
        }

    @Test
    fun `a file that cannot be read is not deleted from the remote`() = unreadableIsNotDeleted(highlightsPath) { setReadable(false) }

    @Test
    fun `nor are the files in a folder that cannot be listed`() = unreadableIsNotDeleted("characters/gs4/tholan") { setReadable(false) }

    @Test
    fun `nor are the files in a folder that cannot be searched`() = unreadableIsNotDeleted("characters/gs4") { setExecutable(false) }

    @Test
    fun `nor is everything when the characters folder cannot be listed`() = unreadableIsNotDeleted("characters") { setReadable(false) }

    private fun unreadableIsNotDeleted(
        rel: String,
        deny: java.io.File.() -> Boolean,
    ) = runBlocking {
        writeLocal(highlightsPath, "base\n")
        sync.sync()
        val target = java.io.File(localPath(rel).toString())
        try {
            val denied = target.deny()
            // Root is let in whatever the permissions say, and Windows has no such permissions.
            val stillOpen = target.canRead() && (target.isFile || target.canExecute())
            assumeTrue("can deny reads here", denied && !stillOpen)

            sync.sync()

            assertEquals("base\n", api.files[highlightsPath]?.content)
            assertEquals("1 couldn't be read here", sync.state.value.message)
        } finally {
            target.setReadable(true)
            target.setExecutable(target.isDirectory)
        }

        // Once it can be read, it is back to being an ordinary file: deleting it is a delete.
        sync.sync()
        assertEquals("Settings up to date.", sync.state.value.message)
        fs.delete(localPath(highlightsPath))
        sync.sync()
        assertNull(api.files[highlightsPath])
    }

    /** Makes deleting [rel] fail during [block], by making its folder read-only. */
    private suspend fun withDeletesBlocked(
        rel: String,
        block: suspend () -> Unit,
    ) {
        val folder = java.io.File(localPath(rel).parent.toString())
        assumeTrue("can make a folder read-only here", folder.setWritable(false) && !Files.isWritable(folder.toPath()))
        try {
            block()
        } finally {
            folder.setWritable(true)
        }
    }

    private val variablesPath = "characters/gs4/tholan/variables.toml"

    private fun variables(foo: String) = "[variables]\nfoo = \"$foo\"\n"

    private suspend fun characterStore() = CharacterConfigStore(root.toString(), fs).also { it.load() }

    private fun syncThrough(store: CharacterConfigStore) =
        WarlockSettingsSync(
            api = api,
            configDirectory = root.toString(),
            fileSystem = fs,
            tokenProvider = { "wlk_test" },
            writeThroughStore = { path, content -> store.writeSectionFile(path, content) },
        )

    private fun localPath(rel: String) = Path(root, *rel.split('/').toTypedArray())

    private fun writeLocal(
        rel: String,
        content: String,
    ) {
        val path = localPath(rel)
        path.parent?.let { if (fs.metadataOrNull(it) == null) fs.createDirectories(it) }
        fs.sink(path).buffered().use { it.writeString(content) }
    }

    private fun readLocal(rel: String): String? {
        val path = localPath(rel)
        if (fs.metadataOrNull(path) == null) return null
        return fs.source(path).buffered().use { it.readString() }
    }
}

/** In-memory [WarlockFilesApi] with compare-and-swap semantics matching the server contract. */
private class FakeFilesApi : WarlockFilesApi {
    data class Stored(
        val content: String,
        val hash: String,
    )

    val files = mutableMapOf<String, Stored>()
    var writeCount = 0
    private var hang: CompletableDeferred<Unit>? = null

    /** The next list or write call never returns; the result completes once that call is reached. */
    fun hangOnNextCall(): CompletableDeferred<Unit> = CompletableDeferred<Unit>().also { hang = it }

    private suspend fun maybeHang() {
        val reached = hang ?: return
        hang = null
        reached.complete(Unit)
        awaitCancellation()
    }

    fun put(
        path: String,
        content: String,
    ) {
        files[path] = Stored(content, sha256Hex(content))
    }

    override suspend fun listWarlockFiles(token: String): ListWarlockFilesResult {
        maybeHang()
        return ListWarlockFilesResult.Success(files.map { WarlockFileMeta(path = it.key, hash = it.value.hash) })
    }

    override suspend fun readWarlockFile(
        token: String,
        path: String,
    ): ReadWarlockFileResult {
        val stored = files[path] ?: return ReadWarlockFileResult.NotFound
        return ReadWarlockFileResult.Success(stored.content, stored.hash, null)
    }

    override suspend fun writeWarlockFile(
        token: String,
        path: String,
        content: String,
        baseHash: String?,
        overwrite: Boolean,
    ): WriteWarlockFileResult {
        maybeHang()
        val current = files[path]
        if (!overwrite) {
            // create-only when baseHash is null; otherwise CAS against the current hash.
            if (baseHash == null && current != null) {
                return WriteWarlockFileResult.Conflict(current.hash, null)
            }
            if (baseHash != null && current?.hash != baseHash) {
                return WriteWarlockFileResult.Conflict(current?.hash, null)
            }
        }
        val hash = sha256Hex(content)
        files[path] = Stored(content, hash)
        writeCount++
        return WriteWarlockFileResult.Success(hash, null)
    }

    override suspend fun deleteWarlockFile(
        token: String,
        path: String,
    ): Boolean {
        files.remove(path)
        return true
    }
}
