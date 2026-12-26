package warlockfe.warlock3.core.prefs.config

import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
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
        fileSystem.ensureParentDir(pendingFile)
        fileSystem.sink(pendingFile).close()

        val characters = characterDao.getAll()
        val configs = (listOf(GLOBAL_CHARACTER_ID) + characters.map { it.id }).distinct().map { readCharacter(it) }
        val clientSettings = clientSettingDao.getAll().associate { it.key to it.value }
        val connections = connectionDao.getAllWithSettings().map { it.toConnectionConfig() }

        configs.forEach { writeCharacter(it) }
        writeClientSettings(clientSettings)
        writeConnectionsAndCharacters(
            connections = connections,
            characters = characters.map { CharacterEntry(id = it.id, gameCode = it.gameCode, name = it.name) },
        )
        fileSystem.delete(pendingFile)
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

    private suspend fun writeCharacter(legacy: CharacterConfig) {
        if (legacy == CharacterConfig(character = legacy.character)) return
        store.mutate(legacy.character) { current ->
            current.copy(
                highlights = current.highlights.plusMissing(legacy.highlights) { it.id },
                names = current.names.plusMissing(legacy.names) { it.id },
                variables = legacy.variables + current.variables,
                aliases = current.aliases.plusMissing(legacy.aliases) { it.id },
                alterations = current.alterations.plusMissing(legacy.alterations) { it.id },
                // The other way around: the defaults are seeded whether or not the migration worked,
                // and must not take a key the user had bound to something else.
                macros = current.macros + legacy.macros,
                presets = legacy.presets + current.presets,
                progressBars = legacy.progressBars + current.progressBars,
                windows = legacy.windows + current.windows,
                settings =
                    current.settings.copy(
                        typeahead = current.settings.typeahead ?: legacy.settings.typeahead,
                        scriptCommandPrefix = current.settings.scriptCommandPrefix ?: legacy.settings.scriptCommandPrefix,
                    ),
            )
        }
    }

    private suspend fun writeClientSettings(legacy: Map<String, String?>) {
        val defaults = ClientConfig()

        // Always write (even when there's nothing to migrate) so client.toml exists afterward and
        // acts as the "already migrated" guard on the next launch.
        clientConfigStore.mutateClient { current ->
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
    ) {
        if (connections.isEmpty() && characters.isEmpty()) return
        clientConfigStore.mutateConnections { current ->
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
