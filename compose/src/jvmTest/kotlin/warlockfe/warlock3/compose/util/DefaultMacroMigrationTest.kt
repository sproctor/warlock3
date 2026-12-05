package warlockfe.warlock3.compose.util

import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.SystemFileSystem
import warlockfe.warlock3.compose.macros.KeyboardKeyMappings
import warlockfe.warlock3.compose.macros.numPadNavigationKeys
import warlockfe.warlock3.core.macro.MacroKeyCombo
import warlockfe.warlock3.core.prefs.SettingsProblems
import warlockfe.warlock3.core.prefs.config.CharacterConfigStore
import warlockfe.warlock3.core.prefs.config.ClientConfigStore
import warlockfe.warlock3.core.prefs.dao.ClientSettingDao
import warlockfe.warlock3.core.prefs.dao.MacroDao
import warlockfe.warlock3.core.prefs.models.ClientSettingEntity
import warlockfe.warlock3.core.prefs.models.MacroEntity
import warlockfe.warlock3.core.prefs.repositories.ClientSettingRepository
import warlockfe.warlock3.core.prefs.repositories.MacroRepository
import warlockfe.warlock3.core.util.WarlockDirs
import java.nio.file.Files
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.io.files.Path as IoPath

class DefaultMacroMigrationTest {
    private val fs = SystemFileSystem
    private lateinit var dir: IoPath
    private lateinit var configDir: String

    @BeforeTest
    fun setUp() {
        dir = IoPath(Files.createTempDirectory("macro-migration-test").toAbsolutePath().toString())
        configDir = dir.toString()
    }

    @OptIn(ExperimentalPathApi::class)
    @AfterTest
    fun tearDown() {
        java.nio.file.Path
            .of(dir.toString())
            .deleteRecursively()
    }

    private fun newMacroRepo(store: CharacterConfigStore) =
        MacroRepository(StubMacroDao, store, KeyboardKeyMappings.keyCodeMap, KeyboardKeyMappings.reverseKeyCodeMap)

    private fun newClientSettings(store: ClientConfigStore) =
        ClientSettingRepository(StubClientSettingDao, store, WarlockDirs("", "", configDir, ""), SettingsProblems(configDir))

    private val ctrlR = MacroKeyCombo(Key.R.keyCode, ctrl = true)
    private val ctrlShiftR = MacroKeyCombo(Key.R.keyCode, ctrl = true, shift = true)

    @Test
    fun freshInstall_seedsAllDefaults_andSetsMarker() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            repo.seedAndMigrateDefaultMacros(settings)

            val combos =
                repo
                    .observeGlobalMacros()
                    .first()
                    .map { it.keyCombo }
                    .toSet()
            assertTrue(defaultGlobalMacros.all { it.keyCombo in combos }, "all defaults should be seeded")
            assertEquals(defaultGlobalMacros.size, combos.size, "no extra or collapsed bindings")
            assertEquals(MACRO_DEFAULTS_VERSION, settings.getMacroDefaultsVersion())
        }

    @Test
    fun existingPreMarkerUser_backfillsAllMissingDefaults() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            // Existing user with only a couple of macros and no version marker (predates the marker).
            // Defaults were added in waves without a migration, so the first run backfills the entire
            // current default set for anything not already bound -- including a NumPad5 default they
            // never had (or had deleted): we'd rather re-add it than leave them without it.
            repo.put("global", MacroKeyCombo(Key.DirectionUp.keyCode), "{HistoryPrev}")
            repo.put("global", MacroKeyCombo(Key.NumPad2.keyCode), "\\xs\\r\\?")
            assertNull(settings.getMacroDefaultsVersion())

            repo.seedAndMigrateDefaultMacros(settings)

            val combos =
                repo
                    .observeGlobalMacros()
                    .first()
                    .map { it.keyCombo }
                    .toSet()
            assertTrue(defaultGlobalMacros.all { it.keyCombo in combos }, "every default is backfilled")
            assertEquals(MACRO_DEFAULTS_VERSION, settings.getMacroDefaultsVersion())
        }

    @Test
    fun reboundNewKey_isPreserved() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            // Existing user (no marker) who rebound Ctrl+R to their own action.
            repo.put("global", MacroKeyCombo(Key.DirectionUp.keyCode), "{HistoryPrev}")
            repo.put("global", ctrlR, "custom action")

            repo.seedAndMigrateDefaultMacros(settings)

            val macros = repo.observeGlobalMacros().first()
            assertEquals("custom action", macros.first { it.keyCombo == ctrlR }.action, "user binding wins")
            assertTrue(macros.any { it.keyCombo == ctrlShiftR }, "the other new default is still added")
        }

    // A user on version 3 gets only the bindings introduced after it, not a re-seeding of everything
    // they have pruned since.
    @Test
    fun upgradeFromVersion3_addsOnlyTheNewWindowMacros() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            repo.put("global", MacroKeyCombo(Key.DirectionUp.keyCode), "{HistoryPrev}")
            settings.putMacroDefaultsVersion(3)

            repo.seedAndMigrateDefaultMacros(settings)

            val macros = repo.observeGlobalMacros().first()
            val actions = macros.associate { it.keyCombo to it.action }
            assertEquals("{Copy}", actions[MacroKeyCombo(Key.C.keyCode, ctrl = true)])
            assertEquals("{Paste}", actions[MacroKeyCombo(Key.V.keyCode, ctrl = true)])
            assertEquals("{Cut}", actions[MacroKeyCombo(Key.X.keyCode, ctrl = true)])
            assertEquals("{SelectAll}", actions[MacroKeyCombo(Key.A.keyCode, ctrl = true)])
            // Nothing from an older wave comes back for a user who had already passed that version.
            assertFalse(ctrlR in actions.keys, "an older default the user deleted stays deleted")
        }

    // Someone who has already bound ctrl-c themselves keeps it.
    @Test
    fun upgradeDoesNotDisturbAnExistingCtrlCBinding() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            val ctrlC = MacroKeyCombo(Key.C.keyCode, ctrl = true)
            repo.put("global", ctrlC, "\\xassess\\r")
            settings.putMacroDefaultsVersion(3)

            repo.seedAndMigrateDefaultMacros(settings)

            val macros = repo.observeGlobalMacros().first()
            val actions = macros.associate { it.keyCombo to it.action }
            assertEquals("\\xassess\\r", actions[ctrlC], "user binding wins")
            // The rest of the wave still lands.
            assertEquals("{Paste}", actions[MacroKeyCombo(Key.V.keyCode, ctrl = true)])
            assertEquals("{Cut}", actions[MacroKeyCombo(Key.X.keyCode, ctrl = true)])
            assertEquals("{SelectAll}", actions[MacroKeyCombo(Key.A.keyCode, ctrl = true)])
        }

    // Version 5 brings Wrayth's remaining default scroll keys, and nothing from version 4.
    @Test
    fun upgradeFromVersion4_addsTheWraythScrollKeys() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            settings.putMacroDefaultsVersion(4)

            repo.seedAndMigrateDefaultMacros(settings)

            val actions = repo.observeGlobalMacros().first().associate { it.keyCombo to it.action }
            assertEquals("{LineUp}", actions[MacroKeyCombo(Key.PageUp.keyCode, shift = true)])
            assertEquals("{LineDown}", actions[MacroKeyCombo(Key.PageDown.keyCode, shift = true)])
            assertEquals("{BufferTop}", actions[MacroKeyCombo(Key.PageUp.keyCode, ctrl = true)])
            assertEquals("{BufferBottom}", actions[MacroKeyCombo(Key.PageDown.keyCode, ctrl = true)])
            assertEquals("{BufferTop}", actions[MacroKeyCombo(Key.MoveHome.keyCode, ctrl = true)])
            assertEquals("{BufferBottom}", actions[MacroKeyCombo(Key.MoveEnd.keyCode, ctrl = true)])
            assertNull(actions[MacroKeyCombo(Key.C.keyCode, ctrl = true)], "version 4 defaults are not re-added")
        }

    // Version 6 binds the same scroll keys on the keypad, which the desktop reports as keys of their
    // own when Num Lock is off.
    @Test
    fun upgradeFromVersion5_addsTheKeypadScrollKeys() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)
            val keys = assertNotNull(numPadNavigationKeys)

            settings.putMacroDefaultsVersion(5)

            repo.seedAndMigrateDefaultMacros(settings)

            val actions = repo.observeGlobalMacros().first().associate { it.keyCombo to it.action }
            assertEquals("{PageUp}", actions[MacroKeyCombo(keys.pageUp.keyCode)])
            assertEquals("{PageDown}", actions[MacroKeyCombo(keys.pageDown.keyCode)])
            assertEquals("{LineUp}", actions[MacroKeyCombo(keys.pageUp.keyCode, shift = true)])
            assertEquals("{LineDown}", actions[MacroKeyCombo(keys.pageDown.keyCode, shift = true)])
            assertEquals("{BufferTop}", actions[MacroKeyCombo(keys.pageUp.keyCode, ctrl = true)])
            assertEquals("{BufferBottom}", actions[MacroKeyCombo(keys.pageDown.keyCode, ctrl = true)])
            assertEquals("{BufferTop}", actions[MacroKeyCombo(keys.home.keyCode, ctrl = true)])
            assertEquals("{BufferBottom}", actions[MacroKeyCombo(keys.end.keyCode, ctrl = true)])
            assertEquals(8, actions.size, "nothing from version 5 or earlier is re-added")
        }

    // A keypad key is saved under a name of its own, not as UNKNOWN or as the dedicated key.
    @Test
    fun keypadKeyBindings_roundTripApartFromTheDedicatedKeys() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val keys = assertNotNull(numPadNavigationKeys)
            val bindings =
                listOf(
                    keys.home,
                    keys.end,
                    keys.pageUp,
                    keys.pageDown,
                    keys.insert,
                    keys.delete,
                    keys.up,
                    keys.down,
                    keys.left,
                    keys.right,
                    keys.begin,
                    Key.MoveHome,
                    Key.MoveEnd,
                    Key.PageUp,
                    Key.PageDown,
                ).mapIndexed { i, key -> MacroKeyCombo(key.keyCode, ctrl = true) to "action $i" }
            bindings.forEach { (combo, action) -> repo.put("global", combo, action) }

            val reloaded = CharacterConfigStore(configDir, fs).also { it.load() }
            val actions =
                newMacroRepo(reloaded)
                    .observeGlobalMacros()
                    .first()
                    .associate { it.keyCombo to it.action }
            assertEquals(bindings.toMap(), actions)
        }

    @Test
    fun markerAtLatest_deletedNewDefaultNotReadded() =
        runBlocking {
            val characterStore = CharacterConfigStore(configDir, fs).also { it.load() }
            val clientStore = ClientConfigStore(configDir, fs).also { it.load() }
            val repo = newMacroRepo(characterStore)
            val settings = newClientSettings(clientStore)

            // Already migrated to the latest version, with the new default deleted by the user.
            repo.put("global", MacroKeyCombo(Key.DirectionUp.keyCode), "{HistoryPrev}")
            settings.putMacroDefaultsVersion(MACRO_DEFAULTS_VERSION)

            repo.seedAndMigrateDefaultMacros(settings)

            val combos =
                repo
                    .observeGlobalMacros()
                    .first()
                    .map { it.keyCombo }
                    .toSet()
            assertFalse(ctrlR in combos, "a deleted default must not return once the marker is current")
        }
}

private object StubMacroDao : MacroDao {
    override suspend fun getGlobalCount(): Int = error("unused")

    override suspend fun getOldMacros(): List<MacroEntity> = error("unused")

    override fun observeGlobals(): Flow<List<MacroEntity>> = error("unused")

    override fun observeByCharacter(characterId: String): Flow<List<MacroEntity>> = error("unused")

    override suspend fun getByCharacter(characterId: String): List<MacroEntity> = error("unused")

    override fun observeByCharacterWithGlobals(characterId: String): Flow<List<MacroEntity>> = error("unused")

    override suspend fun save(macro: MacroEntity) = error("unused")

    override suspend fun delete(
        characterId: String,
        keyString: String,
    ) = error("unused")

    override suspend fun deleteByKey(
        characterId: String,
        key: String,
    ) = error("unused")

    override suspend fun deleteAllGlobals() = error("unused")

    override suspend fun deleteByCharacter(characterId: String) = error("unused")
}

private object StubClientSettingDao : ClientSettingDao {
    override suspend fun getAll(): List<ClientSettingEntity> = error("unused")

    override suspend fun getByKey(key: String): String? = error("unused")

    override fun observeByKey(key: String): Flow<String?> = error("unused")

    override suspend fun removeByKey(key: String) = error("unused")

    override suspend fun save(entity: ClientSettingEntity) = error("unused")
}
