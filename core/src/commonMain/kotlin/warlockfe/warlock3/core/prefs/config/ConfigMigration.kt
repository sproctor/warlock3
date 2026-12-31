package warlockfe.warlock3.core.prefs.config

import co.touchlab.kermit.Logger
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.writeString
import warlockfe.warlock3.core.prefs.dao.AliasDao
import warlockfe.warlock3.core.prefs.dao.AlterationDao
import warlockfe.warlock3.core.prefs.dao.CharacterDao
import warlockfe.warlock3.core.prefs.dao.CharacterSettingDao
import warlockfe.warlock3.core.prefs.dao.ClientSettingDao
import warlockfe.warlock3.core.prefs.dao.ConnectionDao
import warlockfe.warlock3.core.prefs.dao.HighlightDao
import warlockfe.warlock3.core.prefs.dao.NameDao
import warlockfe.warlock3.core.prefs.dao.PresetStyleDao
import warlockfe.warlock3.core.prefs.dao.ProgressBarSettingDao
import warlockfe.warlock3.core.prefs.dao.VariableDao
import warlockfe.warlock3.core.prefs.dao.WindowSettingsDao
import warlockfe.warlock3.core.prefs.mappers.toHighlight
import warlockfe.warlock3.core.prefs.models.ConnectionWithSettings
import warlockfe.warlock3.core.prefs.repositories.MAX_TYPE_AHEAD_KEY
import warlockfe.warlock3.core.prefs.repositories.MacroRepository
import warlockfe.warlock3.core.prefs.repositories.SCRIPT_COMMAND_PREFIX_KEY
import warlockfe.warlock3.core.text.FontConfig

/**
 * One-time migration of settings out of the SQLite database and into the human-editable TOML config
 * files: highlights, names, variables, macros, aliases, alterations, presets, progress bars, window
 * styling, per-character settings, client settings, and the connection/character registry. Reads
 * existing rows through the legacy DAOs and writes them through the config stores. The database
 * tables are left intact so this is non-destructive and reversible.
 *
 * Runs until it has succeeded once. `client.toml` existing means there is nothing to do: the
 * migration always writes it, even with nothing to migrate. But a failed migration does not stop the
 * app, which goes on to write that file itself, so one that has started and not finished also leaves
 * [pendingFile] behind, and that is what makes the next launch try again.
 *
 * The user can have changed settings by then. Everything is read before anything is written, so that
 * a failure to read leaves the files alone however often it is retried, and what is already in the
 * files wins over the row it came from.
 *
 * A file that cannot be written fails the migration only once everything else has been written.
 * [pendingFile] lists each part as it is written, also one that [store] or [clientConfigStore] only
 * manages to save later, long after the migration gave up on it. The next launch leaves those alone:
 * writing one again would bring back whatever the user had since deleted.
 */
class ConfigMigration(
    private val store: CharacterConfigStore,
    private val clientConfigStore: ClientConfigStore,
    private val characterDao: CharacterDao,
    private val highlightDao: HighlightDao,
    private val nameDao: NameDao,
    private val variableDao: VariableDao,
    private val aliasDao: AliasDao,
    private val alterationDao: AlterationDao,
    private val presetStyleDao: PresetStyleDao,
    private val progressBarSettingDao: ProgressBarSettingDao,
    private val windowSettingsDao: WindowSettingsDao,
    private val characterSettingDao: CharacterSettingDao,
    private val clientSettingDao: ClientSettingDao,
    private val connectionDao: ConnectionDao,
    private val macroRepository: MacroRepository,
    private val fileSystem: FileSystem,
    configDirectory: String,
) {
    private val rootDir = Path(configDirectory)
    private val clientConfigFile = Path(rootDir, "client.toml")
    private val pendingFile = Path(rootDir, ".migration-pending")

    /** Throws whatever stopped the migration, having arranged for the next call to try again. */
    suspend fun migrateIfNeeded() {
        if (fileSystem.metadataOrNull(clientConfigFile) != null && fileSystem.metadataOrNull(pendingFile) == null) return
        if (fileSystem.metadataOrNull(pendingFile) == null) {
            fileSystem.ensureParentDir(pendingFile)
            fileSystem.sink(pendingFile).buffered().use {
                it.writeString("# Settings that have been moved here from Warlock's database. Deleted when all of them have.")
            }
        }
        val done =
            fileSystem
                .readTextOrNullIfAbsent(pendingFile)
                .orEmpty()
                .lines()
                .toSet()

        val characters = characterDao.getAll()
        val configs = (listOf(GLOBAL_CHARACTER_ID) + characters.map { it.id }).distinct().map { readCharacter(it) }
        val clientSettings = clientSettingDao.getAll().associate { it.key to it.value }
        val connections = connectionDao.getAllWithSettings().map { it.toConnectionConfig() }

        val failed = mutableListOf<String>()

        // Writes one part, unless an earlier launch already did.
        suspend fun part(
            name: String,
            write: suspend (onSaved: () -> Unit) -> Boolean,
        ) {
            if (name in done) return
            if (!write { recordDone(name) }) failed += name
        }
        for (config in configs) {
            for ((section, merge) in mergesOf(config)) {
                part("${config.character} $section") { onSaved -> store.mutate(config.character, onSaved, merge) }
            }
        }
        part("client") { onSaved -> writeClientSettings(clientSettings, onSaved) }
        part("connections") { onSaved ->
            writeConnectionsAndCharacters(
                onSaved = onSaved,
                connections = connections,
                characters = characters.map { CharacterEntry(id = it.id, gameCode = it.gameCode, name = it.name) },
            )
        }
        if (failed.isNotEmpty()) throw IOException("Could not write the migrated settings: ${failed.joinToString()}")
        fileSystem.delete(pendingFile)
    }

    /**
     * Adds to [pendingFile] that the part called [name] is written. Added at the end, because on a full
     * disk that fits where a new version of the file would not.
     */
    private fun recordDone(name: String) {
        runCatching {
            fileSystem.sink(pendingFile, append = true).buffered().use { it.writeString("\n$name") }
        }.onFailure { Logger.e(it) { "Could not record that $name was migrated" } }
    }

    private suspend fun readCharacter(id: String): CharacterConfig {
        val highlights = highlightDao.getHighlightsByCharacter(id).map { it.toHighlight().toConfig() }
        val names = nameDao.getByCharacter(id).map { it.toConfig() }
        val variables = variableDao.getAllByCharacter(id).associate { it.name to it.value }
        val aliases = aliasDao.getByCharacter(id).map { it.toConfig() }
        val alterations = alterationDao.getAlterationsByCharacter(id).map { it.toConfig() }
        val macros = macroRepository.exportLegacyMacros(id)
        val presets =
            presetStyleDao.getByCharacter(id).associate { entity ->
                entity.presetId to
                    PresetStyleConfig(
                        textColor = entity.textColor,
                        backgroundColor = entity.backgroundColor,
                        entireLine = entity.entireLine,
                        bold = entity.bold,
                        italic = entity.italic,
                        underline = entity.underline,
                    )
            }
        val progressBars = progressBarSettingDao.getByCharacter(id).associate { it.id to it.toConfig() }
        val windows =
            windowSettingsDao
                .getByCharacter(id)
                .mapNotNull { entity ->
                    val style =
                        WindowStyleConfig(
                            textColor = entity.textColor,
                            backgroundColor = entity.backgroundColor,
                            font =
                                FontConfig(
                                    family = entity.fontFamily,
                                    size = entity.fontSize,
                                    weight = entity.fontWeight,
                                ).takeUnless { it.isEmpty() },
                            nameFilter = entity.nameFilter,
                        )
                    // Only carry over windows that actually customized their styling.
                    if (style == WindowStyleConfig()) null else entity.name to style
                }.toMap()
        val characterSettings = characterSettingDao.getByCharacter(id).associate { it.key to it.value }
        val settings =
            CharacterSettingsConfig(
                typeahead = characterSettings[MAX_TYPE_AHEAD_KEY]?.toIntOrNull(),
                scriptCommandPrefix = characterSettings[SCRIPT_COMMAND_PREFIX_KEY],
            )

        return CharacterConfig(
            character = id,
            highlights = highlights,
            names = names,
            variables = variables,
            aliases = aliases,
            alterations = alterations,
            macros = macros,
            presets = presets,
            progressBars = progressBars,
            windows = windows,
            settings = settings,
        )
    }

    /**
     * How to add each section of [legacy] to the config already in the files. One by one, since each
     * has its own file, and can fail to be written while the others are.
     */
    private fun mergesOf(legacy: CharacterConfig): Map<String, (CharacterConfig) -> CharacterConfig> {
        if (legacy == CharacterConfig(character = legacy.character)) return emptyMap()
        return mapOf(
            "highlights" to { it.copy(highlights = it.highlights.plusMissing(legacy.highlights) { entry -> entry.id }) },
            "names" to { it.copy(names = it.names.plusMissing(legacy.names) { entry -> entry.id }) },
            "variables" to { it.copy(variables = legacy.variables + it.variables) },
            "aliases" to { it.copy(aliases = it.aliases.plusMissing(legacy.aliases) { entry -> entry.id }) },
            "alterations" to { it.copy(alterations = it.alterations.plusMissing(legacy.alterations) { entry -> entry.id }) },
            // The other way around: the defaults are seeded whether or not the migration worked,
            // and must not take a key the user had bound to something else.
            "macros" to { it.copy(macros = it.macros + legacy.macros) },
            "presets" to { it.copy(presets = legacy.presets + it.presets) },
            "progressBars" to { it.copy(progressBars = legacy.progressBars + it.progressBars) },
            "windows" to { it.copy(windows = legacy.windows + it.windows) },
            "settings" to {
                it.copy(
                    settings =
                        it.settings.copy(
                            typeahead = it.settings.typeahead ?: legacy.settings.typeahead,
                            scriptCommandPrefix = it.settings.scriptCommandPrefix ?: legacy.settings.scriptCommandPrefix,
                        ),
                )
            },
        )
    }

    private suspend fun writeClientSettings(
        legacy: Map<String, String?>,
        onSaved: () -> Unit,
    ): Boolean {
        val defaults = ClientConfig()

        // Always write (even when there's nothing to migrate) so client.toml exists afterward and
        // acts as the "already migrated" guard on the next launch.
        return clientConfigStore.mutateClient(onSaved) { current ->
            // These have no "unset" to tell a choice from the default by, only a different value.
            fun flag(
                key: String,
                value: (ClientConfig) -> Boolean,
            ): Boolean = legacy[key]?.toBooleanStrictOrNull()?.takeIf { value(current) == value(defaults) } ?: value(current)

            current.copy(
                theme = current.theme ?: legacy["theme"],
                scrollback = current.scrollback ?: legacy["scrollback"]?.toIntOrNull(),
                markLinks = flag("markLinks") { it.markLinks },
                showImages = flag("showImages") { it.showImages },
                logPath = current.logPath ?: legacy["logPath"],
                logType = current.logType ?: legacy["logType"],
                logTimestamps = flag("logTimestamps") { it.logTimestamps },
                skinFile = current.skinFile ?: legacy["skinFile"],
                releaseChannel = current.releaseChannel ?: legacy["releaseChannel"],
            )
        }
    }

    private suspend fun writeConnectionsAndCharacters(
        connections: List<ConnectionConfig>,
        characters: List<CharacterEntry>,
        onSaved: () -> Unit,
    ): Boolean {
        if (connections.isEmpty() && characters.isEmpty()) return true
        return clientConfigStore.mutateConnections(onSaved) { current ->
            current.copy(
                characters = current.characters.plusMissing(characters) { it.id },
                connections = current.connections.plusMissing(connections) { it.id },
            )
        }
    }
}

/** Adds the [legacy] entries not already here by [id]. An entry somebody wrote by hand may have none. */
private fun <T> List<T>.plusMissing(
    legacy: List<T>,
    id: (T) -> String?,
): List<T> {
    val present = mapTo(mutableSetOf(), id)
    return this + legacy.filter { id(it) !in present }
}

private fun ConnectionWithSettings.toConnectionConfig(): ConnectionConfig {
    val s = settings.associate { it.key to it.value }
    return ConnectionConfig(
        id = connection.id,
        name = connection.name,
        username = connection.username,
        gameCode = connection.gameCode,
        character = connection.character,
        proxyEnabled = s["proxyEnabled"]?.toBooleanStrictOrNull() == true,
        proxyLaunchCommand = s["proxyLaunchCommand"],
        proxyHost = s["proxyHost"],
        proxyPort = s["proxyPort"],
    )
}
