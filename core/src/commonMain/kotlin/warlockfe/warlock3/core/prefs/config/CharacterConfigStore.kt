package warlockfe.warlock3.core.prefs.config

import co.touchlab.kermit.Logger
import dev.eav.tomlkt.Toml
import dev.eav.tomlkt.TomlElement
import dev.eav.tomlkt.TomlLiteral
import dev.eav.tomlkt.TomlTable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.readString
import warlockfe.warlock3.core.prefs.SettingsProblem
import warlockfe.warlock3.core.prefs.SettingsProblems
import warlockfe.warlock3.core.prefs.SettingsUnreadableException
import warlockfe.warlock3.core.prefs.describeForUser
import warlockfe.warlock3.core.text.Background
import warlockfe.warlock3.core.text.FontConfig
import warlockfe.warlock3.core.text.StyleLayer
import kotlin.uuid.Uuid

const val GLOBAL_CHARACTER_ID = "global"

/**
 * Human-editable, file-backed store for per-character config (highlights, names, variables, macros,
 * aliases, alterations, presets, progress bars, window styling, settings).
 *
 * Each character gets a directory `characters/<gameCode>/<name>/` (or `characters/global/` for the
 * shared config), with one TOML file per section (`highlights.toml`, `variables.toml`, ...). Splitting
 * by section keeps high-churn sections (e.g. variables, rewritten constantly by scripts) cheap to save
 * and lets a hand edit to one section not touch the others. A [mutate] only rewrites the section files
 * that actually changed.
 *
 * The store keeps every config in memory as the single source of truth (so reads are reactive and
 * cheap). The Highlight/Name/Variable/... repositories all funnel through this store so their writes
 * never clobber each other.
 */
class CharacterConfigStore(
    configDirectory: String,
    private val fileSystem: FileSystem,
    private val settingsProblems: SettingsProblems = SettingsProblems(configDirectory),
) {
    private val rootDir = Path(configDirectory)
    private val charactersDir = Path(rootDir, "characters")

    private val toml =
        Toml {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private val writeMutex = Mutex()
    private val state = MutableStateFlow<Map<String, CharacterConfig>>(emptyMap())

    // The last-parsed TOML document for each (character, section), used as the comment/formatting
    // template when we re-encode on save so hand-written comments survive the rewrite. Only touched
    // during [load] and on the write path (under [writeMutex]).
    private val templates = mutableMapOf<String, MutableMap<Section, TomlTable>>()

    // The sections whose last save failed, so that memory is ahead of the file. Until one is saved it
    // is not read back from there, which would undo the user's change, and every [mutate] tries to
    // save it again. Only touched during [load] and on the write path (under [writeMutex]).
    private val unsaved = mutableMapOf<String, MutableMap<Section, UnsavedSection>>()

    /** Exposed for tests/diagnostics; observers should prefer [observe]. */
    val configs: StateFlow<Map<String, CharacterConfig>> = state

    fun observe(characterId: String): Flow<CharacterConfig> =
        state
            .map { it[characterId] ?: CharacterConfig(character = characterId) }
            .distinctUntilChanged()

    fun current(characterId: String): CharacterConfig = state.value[characterId] ?: CharacterConfig(character = characterId)

    fun snapshot(): Map<String, CharacterConfig> = state.value

    /**
     * The on-disk directory where a character's files live (the per-section config files, and the
     * command-history file). Exposed so sibling repositories can store their files alongside the
     * config using the same `characters/<gameCode>/<name>/` layout.
     */
    fun directoryFor(characterId: String): Path = dirForCharacter(characterId)

    /**
     * Reads every character's config files from disk into memory. Hand-authored entries missing an
     * `id` are assigned one and the affected section files are rewritten so the id stays stable across
     * launches. Safe to call before any data exists (results in an empty store).
     */
    suspend fun load() {
        templates.clear()
        unsaved.clear()
        val loaded = mutableMapOf<String, CharacterConfig>()
        for (dir in listCharacterDirs()) {
            val characterId = characterIdFromDir(dir)
            val files = readCharacterDir(dir, characterId)
            loaded[characterId] = files.config
            templates[characterId] = files.templates
        }
        // Normalize each config (fill missing ids, fold the legacy "default" preset into the base
        // style), persisting only the sections that actually changed.
        val normalized = mutableMapOf<String, CharacterConfig>()
        val changedSections = mutableMapOf<String, MutableSet<Section>>()
        for ((key, config) in loaded) {
            val (withIds, idsChanged) = config.withGeneratedIds()
            if (idsChanged) changedSections.getOrPut(key) { mutableSetOf() }.addAll(ID_SECTIONS)
            val (folded, foldChanged) = withIds.foldLegacyDefaultPreset()
            if (foldChanged) changedSections.getOrPut(key) { mutableSetOf() }.addAll(listOf(Section.PRESETS, Section.SETTINGS))
            normalized[key] = folded
        }
        state.value = normalized
        for ((key, sections) in changedSections) {
            writeMutex.withLock {
                ensureDir(charactersDir)
                withFileLock(lockFileFor(key)) {
                    val dir = dirForCharacter(key)
                    for (section in sections) saveSection(key, dir, section, normalized.getValue(key))
                }
            }
        }
    }

    /**
     * Watches the config directory and reloads any section file changed out of band (a hand edit, or a
     * save from another app instance) into memory, so observers see the latest content. Call once after
     * [load]; the watch runs for the lifetime of [scope].
     */
    fun startWatching(scope: CoroutineScope) {
        scope.launch {
            watchConfigChanges(rootDir.toString()).collect { changedPath ->
                reloadFile(Path(changedPath))
            }
        }
    }

    // Reload a single externally-changed section file. Reads under [writeMutex] so it can't race a
    // concurrent mutate, and skips when the content already matches memory (e.g. our own save echoing
    // back). Files that aren't a known section (client.toml, etc.) are ignored.
    internal suspend fun reloadFile(path: Path) {
        val section = Section.entries.firstOrNull { it.fileName == path.name } ?: return
        val dir = path.parent ?: return
        val characterId = characterIdFromDir(dir)
        writeMutex.withLock {
            val unsavedSections = unsaved[characterId]
            // A save of ours from before the one that failed can be noticed only now. That is no news,
            // and reading it back would undo the change that is still to be saved.
            val waiting = unsavedSections?.get(section)
            if (waiting != null && textOrNull(path) == waiting.fileText) return@withLock
            val current = state.value[characterId] ?: CharacterConfig(character = characterId)
            if (fileSystem.metadataOrNull(path) == null) {
                // Section file deleted out of band: clear that section.
                unsavedSections?.remove(section)
                val cleared = section.clear(current)
                if (cleared != current) {
                    templates[characterId]?.remove(section)
                    state.value = state.value + (characterId to cleared)
                }
                return@withLock
            }
            val read =
                runCatching {
                    val text = fileSystem.source(path).buffered().use { it.readString() }
                    val element = toml.parseToTomlTable(text)
                    element to section.decodeInto(toml, element, current)
                }.onFailure {
                    Logger.e(it) { "Failed to reload config file $path; ignoring it" }
                }.getOrNull() ?: return@withLock
            // Someone else wrote it since, so what they wrote is what counts.
            unsavedSections?.remove(section)
            val (element, decoded) = read
            val (updated, _) = decoded.clampFontWeights().foldLegacyDefaultPreset()
            if (updated != current) {
                templates.getOrPut(characterId) { mutableMapOf() }[section] = element
                state.value = state.value + (characterId to updated)
            }
        }
    }

    /**
     * Changes a character's config, and saves the sections that changed. Returns whether they were
     * all saved. One that was not has been reported to the user, and is still changed in memory.
     *
     * [onSaved] is called once they are all saved: before this returns, or by the later [mutate] that
     * saves the last of them. It never is if a file is changed by someone else before that.
     */
    suspend fun mutate(
        characterId: String,
        onSaved: (() -> Unit)? = null,
        transform: (CharacterConfig) -> CharacterConfig,
    ): Boolean {
        val dir = dirForCharacter(characterId)
        val failed = mutableSetOf<Section>()
        writeMutex.withLock {
            withFileLock(lockFileFor(characterId)) {
                // Read-modify-write against the current on-disk files so a concurrent write from another
                // app instance isn't clobbered: re-read inside the lock, apply the transform to that,
                // then persist only the sections that changed.
                val onDisk = readCharacterDir(dir, characterId, lastRead = current(characterId))
                // A section we could not read keeps its value from memory, so also its comments.
                val lastTemplates = templates[characterId].orEmpty().filterKeys { it in onDisk.unreadable }
                templates[characterId] = onDisk.templates.apply { putAll(lastTemplates) }
                val base = onDisk.config.copy(character = characterId)
                val updated = transform(base).copy(character = characterId)
                state.value = state.value + (characterId to updated)
                for (section in Section.entries) {
                    val changed = section.get(base) != section.get(updated)
                    if (!changed && section !in unsaved[characterId].orEmpty()) continue
                    val sectionSaved = saveSection(characterId, dir, section, updated, unreadable = section in onDisk.unreadable)
                    if (changed && !sectionSaved) failed += section
                }
                if (onSaved != null) {
                    if (failed.isEmpty()) onSaved()
                    val waiting = failed.toMutableSet()
                    for (section in failed) {
                        unsaved.getValue(characterId).getValue(section).whenSaved += {
                            waiting -= section
                            if (waiting.isEmpty()) onSaved()
                        }
                    }
                }
            }
        }
        return failed.isEmpty()
    }

    /**
     * Overwrite a single section file at [path] with [content] (raw TOML), serialized against in-app
     * edits via the same in-memory write lock and cross-process file lock that [mutate] uses, then
     * update the in-memory config to match. The bytes are written **verbatim** (not re-encoded), so a
     * caller that tracks content hashes (e.g. settings sync) sees exactly what it wrote.
     *
     * Intended for writing a file pulled from an external source (settings sync) without racing a
     * concurrent in-app save. [path] must be a known section file under `characters/`; anything else
     * is [SectionFileWrite.NOT_A_SECTION], so the caller can fall back to its own write. A write that
     * fails has been reported to the user, and leaves both the old file and the in-memory config as
     * they were.
     */
    suspend fun writeSectionFile(
        path: Path,
        content: String,
    ): SectionFileWrite {
        val section = Section.entries.firstOrNull { it.fileName == path.name } ?: return SectionFileWrite.NOT_A_SECTION
        val dir = path.parent ?: return SectionFileWrite.NOT_A_SECTION
        val characterId = characterIdFromDir(dir)
        var written = false
        writeMutex.withLock {
            withFileLock(lockFileFor(characterId)) {
                written =
                    settingsProblems.reportingSave(path, what = section.describe(characterId)) {
                        ensureDir(dir)
                        fileSystem.writeTextAtomically(path, content)
                    }
                if (!written) return@withFileLock
                runCatching {
                    // Update in-memory state + comment template from exactly the bytes we wrote.
                    val element = toml.parseToTomlTable(content)
                    val current = state.value[characterId] ?: CharacterConfig(character = characterId)
                    val decoded = section.decodeInto(toml, element, current).copy(character = characterId)
                    val (updated, _) = decoded.clampFontWeights().foldLegacyDefaultPreset()
                    templates.getOrPut(characterId) { mutableMapOf() }[section] = element
                    state.value = state.value + (characterId to updated)
                }.onFailure {
                    Logger.e(it) { "Failed to read back section file $path" }
                }
            }
        }
        return if (written) SectionFileWrite.WRITTEN else SectionFileWrite.FAILED
    }

    // --- file layout ---

    private fun listCharacterDirs(): List<Path> {
        if (fileSystem.metadataOrNull(charactersDir)?.isDirectory != true) return emptyList()
        val dirs = mutableListOf<Path>()
        for (entry in fileSystem.list(charactersDir)) {
            if (fileSystem.metadataOrNull(entry)?.isDirectory != true) continue
            if (isCharacterDir(entry)) {
                // e.g. characters/global
                dirs += entry
            } else {
                // a gameCode dir: its subdirectories are the character dirs
                for (sub in fileSystem.list(entry)) {
                    if (fileSystem.metadataOrNull(sub)?.isDirectory == true && isCharacterDir(sub)) {
                        dirs += sub
                    }
                }
            }
        }
        return dirs
    }

    // A character dir is one that directly contains at least one section file. Decided from the
    // listing for the same reason [readCharacterDir] is: a directory we may not search reports every
    // child as missing, which would drop the character silently. Only [load] walks these, so a
    // directory that cannot be listed is always allowed to stop the launch.
    private fun isCharacterDir(dir: Path): Boolean =
        fileSystem
            .entryNames(dir, failOnUnreadable = true)
            .let { names -> Section.entries.any { it.fileName in names } }

    // Character ids look like "gs4:tholan"; lay them out as characters/<gameCode>/<name>/ so the files
    // are easy to browse. The id isn't stored in the files; it's derived from the directory layout.
    private fun dirForCharacter(characterId: String): Path {
        if (characterId == GLOBAL_CHARACTER_ID) return Path(charactersDir, GLOBAL_CHARACTER_ID)
        val colon = characterId.indexOf(':')
        return if (colon >= 0) {
            val gameCode = sanitize(characterId.substring(0, colon))
            val name = sanitize(characterId.substring(colon + 1))
            Path(Path(charactersDir, gameCode), name)
        } else {
            Path(charactersDir, sanitize(characterId))
        }
    }

    private fun characterIdFromDir(dir: Path): String {
        val name = dir.name
        val parent = dir.parent
        // characters/<gameCode>/<name> -> "gameCode:name"; characters/<name> (e.g. global) -> "name".
        return if (parent != null && parent.name != charactersDir.name) "${parent.name}:$name" else name
    }

    private fun sanitize(component: String): String =
        component.map { c -> if (c.isLetterOrDigit() || c == '-' || c == '_' || c == '.') c else '_' }.joinToString("")

    // A hidden `.lock` file in characters/ that we hold the cross-process lock on while writing a
    // character's section files. Kept out of the character dir so it isn't a config file and doesn't
    // force the dir to exist before locking.
    private fun lockFileFor(characterId: String): Path = Path(charactersDir, ".${sanitize(characterId)}.lock")

    private fun ensureDir(dir: Path) {
        if (fileSystem.metadataOrNull(dir) == null) {
            fileSystem.createDirectories(dir)
        }
    }

    // --- per-section read/write ---

    /**
     * Every section file the character's directory holds.
     *
     * A file that is there but cannot be read must not be mistaken for one that is not there,
     * because that reads as a character with no highlights and the next save writes that emptiness
     * over them (see [SettingsUnreadableException]). At startup, when there is no [lastRead], it
     * stops the launch. Later there is no launch left to abort, so the section keeps the value it
     * has in [lastRead] and is listed in [CharacterFiles.unreadable]. An [unsaved] section keeps it
     * too, whatever the file says.
     */
    private fun readCharacterDir(
        dir: Path,
        characterId: String,
        lastRead: CharacterConfig? = null,
    ): CharacterFiles {
        val keep = if (lastRead == null) emptySet() else unsaved[characterId].orEmpty().keys
        var config = lastRead ?: CharacterConfig(character = characterId)
        val sectionTemplates = mutableMapOf<Section, TomlTable>()
        val unreadable = mutableSetOf<Section>()
        // Listed once, and used to decide which sections are there: stat'ing each file cannot tell
        // a missing one from one in a directory we may not search (see [entryNames]). A directory
        // that is there but unlistable is the character's settings, not the absence of them, so it
        // is treated the same way as an unreadable section file.
        val present =
            try {
                fileSystem.entryNames(dir, failOnUnreadable = true)
            } catch (e: Exception) {
                if (lastRead == null) {
                    throw SettingsUnreadableException(
                        SettingsProblem.unreadable(
                            what = "the settings folder for $characterId",
                            reason = e.describeForUser(),
                            settingsLocation = dir.toString(),
                        ),
                    )
                }
                Logger.e(e) { "Failed to list config directory $dir; keeping the settings already loaded" }
                return CharacterFiles(config, sectionTemplates, unreadable = Section.entries.toSet())
            }
        for (section in Section.entries) {
            val path = Path(dir, section.fileName)
            if (section.fileName !in present) {
                if (section !in keep) config = section.clear(config)
                continue
            }
            runCatching {
                val text = fileSystem.source(path).buffered().use { it.readString() }
                val element = toml.parseToTomlTable(text)
                element to section.decodeInto(toml, element, config)
            }.onSuccess { (element, decoded) ->
                sectionTemplates[section] = element
                if (section !in keep) config = decoded
            }.onFailure {
                if (lastRead == null) {
                    throw SettingsUnreadableException(
                        SettingsProblem.unreadable(
                            what = section.describe(characterId),
                            reason = it.describeForUser(),
                            settingsLocation = dir.toString(),
                        ),
                    )
                }
                Logger.e(it) { "Failed to read config file $path; keeping the settings already loaded" }
                unreadable += section
            }
        }
        return CharacterFiles(config.clampFontWeights(), sectionTemplates, unreadable)
    }

    /**
     * Moves a section file we could not read out of the way of the one about to be saved in its
     * place, so what the user wrote in it is still there to be fixed. Throws if it could not be
     * moved, in which case it must not be written over.
     */
    private fun setAside(file: Path) {
        val taken = fileSystem.entryNames(checkNotNull(file.parent), failOnUnreadable = true)
        val name = "${file.name}.unreadable"
        val free = if (name !in taken) name else generateSequence(2) { it + 1 }.map { "$name$it" }.first { it !in taken }
        fileSystem.atomicMove(file, Path(checkNotNull(file.parent), free))
        Logger.w { "Kept the unreadable $file as $free" }
    }

    /**
     * Saves one section of [config], first moving the file there out of the way if it is [unreadable].
     * Returns whether it worked; if not, the user has been told.
     */
    private fun saveSection(
        characterId: String,
        dir: Path,
        section: Section,
        config: CharacterConfig,
        unreadable: Boolean = false,
    ): Boolean {
        val file = Path(dir, section.fileName)
        val saved =
            settingsProblems.reportingSave(file, what = section.describe(characterId)) {
                if (unreadable) setAside(file)
                persistSection(characterId, dir, section, config)
            }
        val unsavedSections = unsaved.getOrPut(characterId) { mutableMapOf() }
        if (saved) {
            unsavedSections.remove(section)?.whenSaved?.forEach { it() }
        } else if (section !in unsavedSections) {
            unsavedSections[section] = UnsavedSection(textOrNull(file))
        }
        return saved
    }

    /** What is in [file], or null if it isn't there or can't be read. */
    private fun textOrNull(file: Path): String? = runCatching { fileSystem.source(file).buffered().use { it.readString() } }.getOrNull()

    private fun persistSection(
        characterId: String,
        dir: Path,
        section: Section,
        config: CharacterConfig,
    ) {
        val target = Path(dir, section.fileName)
        if (isSectionEmpty(section, config)) {
            // Nothing to store: drop the file (and its template) rather than leave an empty one behind.
            if (fileSystem.metadataOrNull(target) != null) fileSystem.delete(target)
            templates[characterId]?.remove(section)
            return
        }
        ensureDir(dir)
        // Re-encode against the previously parsed document when we have one so existing comments are
        // carried over (matched to list entries by their `id` so a comment follows an entry across
        // reorders). Brand-new files have no template and just encode fresh.
        val template = templates[characterId]?.get(section)
        val text = section.encode(toml, config, template)
        fileSystem.writeTextAtomically(target, text)
        // Refresh the template from what we just wrote so the next save builds on current comments.
        templates.getOrPut(characterId) { mutableMapOf() }[section] = toml.parseToTomlTable(text)
    }

    private fun isSectionEmpty(
        section: Section,
        config: CharacterConfig,
    ): Boolean =
        when (val value = section.get(config)) {
            is List<*> -> value.isEmpty()
            is Map<*, *> -> value.isEmpty()
            is ActionsFile -> value.toolbar.isEmpty() && value.actions.isEmpty()
            is CharacterSettingsConfig -> value == CharacterSettingsConfig()
            else -> true
        }
}

/** What became of a [CharacterConfigStore.writeSectionFile]. */
enum class SectionFileWrite {
    WRITTEN,

    /** It is the store's file, but it could not be written. The old one, if any, is still there. */
    FAILED,

    /** Not one of the store's files, so nothing was tried. */
    NOT_A_SECTION,
}

/** A section [CharacterConfigStore] has in memory that could not be saved. */
private class UnsavedSection(
    /** What was in its file when the first save failed: the last version we know of, or null if none. */
    val fileText: String?,
) {
    val whenSaved = mutableListOf<() -> Unit>()
}

/** What [CharacterConfigStore] found in a character's directory. */
private class CharacterFiles(
    val config: CharacterConfig,
    val templates: MutableMap<Section, TomlTable>,
    /** The sections whose files are there but could not be read, so [config] lacks what is in them. */
    val unreadable: Set<Section>,
)

// The per-section file contents. The file name already names the section, but each is wrapped in a
// single-key table so the TOML root is always a table (settings.toml uses CharacterSettingsConfig
// directly, since its fields are already the root scalars). Each section carries its own
// read/encode/clear behavior so adding one is a single edit here rather than several parallel `when`s.
private enum class Section(
    val fileName: String,
    val get: (config: CharacterConfig) -> Any,
    val clear: (config: CharacterConfig) -> CharacterConfig,
    val encode: (toml: Toml, config: CharacterConfig, template: TomlTable?) -> String,
    val decodeInto: (toml: Toml, element: TomlTable, config: CharacterConfig) -> CharacterConfig,
) {
    HIGHLIGHTS(
        fileName = "highlights.toml",
        get = { it.highlights },
        clear = { it.copy(highlights = emptyList()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(HighlightsFile.serializer(), HighlightsFile(config.highlights), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(highlights = toml.decodeFromTomlElement(HighlightsFile.serializer(), element).highlights)
        },
    ),
    NAMES(
        fileName = "names.toml",
        get = { it.names },
        clear = { it.copy(names = emptyList()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(NamesFile.serializer(), NamesFile(config.names), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(names = toml.decodeFromTomlElement(NamesFile.serializer(), element).names)
        },
    ),
    IGNORES(
        fileName = "ignores.toml",
        get = { it.ignores },
        clear = { it.copy(ignores = emptyList()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(IgnoresFile.serializer(), IgnoresFile(config.ignores), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(ignores = toml.decodeFromTomlElement(IgnoresFile.serializer(), element).ignores)
        },
    ),
    ALIASES(
        fileName = "aliases.toml",
        get = { it.aliases },
        clear = { it.copy(aliases = emptyList()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(AliasesFile.serializer(), AliasesFile(config.aliases), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(aliases = toml.decodeFromTomlElement(AliasesFile.serializer(), element).aliases)
        },
    ),
    ALTERATIONS(
        fileName = "alterations.toml",
        get = { it.alterations },
        clear = { it.copy(alterations = emptyList()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(AlterationsFile.serializer(), AlterationsFile(config.alterations), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(alterations = toml.decodeFromTomlElement(AlterationsFile.serializer(), element).alterations)
        },
    ),
    ACTIONS(
        fileName = "actions.toml",
        // The actions pool and the toolbar share one file, so the change-detection key covers both.
        get = { ActionsFile(it.toolbar, it.actions) },
        clear = { it.copy(toolbar = emptyList(), actions = emptyList()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(ActionsFile.serializer(), ActionsFile(config.toolbar, config.actions), template)
        },
        decodeInto = { toml, element, config ->
            val file = toml.decodeFromTomlElement(ActionsFile.serializer(), element)
            config.copy(toolbar = file.toolbar, actions = file.actions)
        },
    ),
    VARIABLES(
        fileName = "variables.toml",
        get = { it.variables },
        clear = { it.copy(variables = emptyMap()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(VariablesFile.serializer(), VariablesFile(config.variables), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(variables = toml.decodeFromTomlElement(VariablesFile.serializer(), element).variables)
        },
    ),
    MACROS(
        fileName = "macros.toml",
        get = { it.macros },
        clear = { it.copy(macros = emptyMap()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(MacrosFile.serializer(), MacrosFile(config.macros), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(macros = toml.decodeFromTomlElement(MacrosFile.serializer(), element).macros)
        },
    ),
    PRESETS(
        fileName = "presets.toml",
        get = { it.presets },
        clear = { it.copy(presets = emptyMap()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(PresetsFile.serializer(), PresetsFile(config.presets), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(presets = toml.decodeFromTomlElement(PresetsFile.serializer(), element).presets)
        },
    ),
    PROGRESS_BARS(
        fileName = "progressbars.toml",
        get = { it.progressBars },
        clear = { it.copy(progressBars = emptyMap()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(ProgressBarsFile.serializer(), ProgressBarsFile(config.progressBars), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(progressBars = toml.decodeFromTomlElement(ProgressBarsFile.serializer(), element).progressBars)
        },
    ),
    WINDOWS(
        fileName = "windows.toml",
        get = { it.windows },
        clear = { it.copy(windows = emptyMap()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(WindowsFile.serializer(), WindowsFile(config.windows), template)
        },
        decodeInto = { toml, element, config ->
            config.copy(windows = toml.decodeFromTomlElement(WindowsFile.serializer(), element).windows)
        },
    ),
    SETTINGS(
        fileName = "settings.toml",
        get = { it.settings },
        clear = { it.copy(settings = CharacterSettingsConfig()) },
        encode = { toml, config, template ->
            toml.encodeWithTemplate(CharacterSettingsConfig.serializer(), config.settings, template)
        },
        decodeInto = { toml, element, config ->
            config.copy(settings = toml.decodeFromTomlElement(CharacterSettingsConfig.serializer(), element))
        },
    ),
}

/** A character's section file in the words the user reads. */
private fun Section.describe(characterId: String): String = "$fileName for $characterId"

// Sections whose entries carry an `id` that may be generated on load.
private val ID_SECTIONS =
    listOf(Section.HIGHLIGHTS, Section.NAMES, Section.IGNORES, Section.ALIASES, Section.ALTERATIONS, Section.ACTIONS)

// Identity for comment carry-over: match array entries (highlights, names, ...) by their `id` so a
// comment follows its entry when the list is reordered. Entries without an id fall back to position.
internal val CONFIG_ELEMENT_KEY: (TomlElement) -> Any? = { element ->
    (element as? TomlTable)?.get("id")?.let { (it as? TomlLiteral)?.content }
}

// A Compose FontWeight must be in 1..1000; a hand-edited (or otherwise out-of-range) weight would
// otherwise crash composition wherever the style reaches a SpanStyle/TextStyle. Clamped once here, right
// after decoding a section from disk, so every in-memory consumer (mappers, direct FontConfig reads like
// a window's per-window font override) sees an already-valid value.
private const val MIN_FONT_WEIGHT = 1
private const val MAX_FONT_WEIGHT = 1000

private fun Int?.clampFontWeight(): Int? = this?.coerceIn(MIN_FONT_WEIGHT, MAX_FONT_WEIGHT)

private fun FontConfig?.clampFontWeight(): FontConfig? = this?.copy(weight = weight.clampFontWeight())

internal fun CharacterConfig.clampFontWeights(): CharacterConfig =
    copy(
        presets = presets.mapValues { (_, p) -> p.copy(weight = p.weight.clampFontWeight()) },
        highlights =
            highlights.map { h ->
                h.copy(styles = h.styles.map { it.copy(weight = it.weight.clampFontWeight()) })
            },
        names = names.map { it.copy(weight = it.weight.clampFontWeight()) },
        windows =
            windows.mapValues { (_, w) ->
                w.copy(weight = w.weight.clampFontWeight(), font = w.font.clampFontWeight(), monoFont = w.monoFont.clampFontWeight())
            },
        settings =
            settings.copy(
                defaultFont = settings.defaultFont.clampFontWeight(),
                monoFont = settings.monoFont.clampFontWeight(),
            ),
    )

/**
 * The base ("default text") style used to be a preset keyed "default". It is now a first-class part of
 * the character settings, so fold any lingering `presets["default"]` into the base style and drop it.
 * Base values the user has already set win; the legacy preset only fills the attributes the base leaves
 * unset. Returns the (possibly) rewritten config and whether anything changed.
 */
private fun CharacterConfig.foldLegacyDefaultPreset(): Pair<CharacterConfig, Boolean> {
    val legacy = presets["default"] ?: return this to false
    val base = settings.toBaseStyleLayer()
    val fill = legacy.toStyleLayer()
    val merged =
        StyleLayer(
            textColor = base.textColor ?: fill.textColor,
            background = if (base.background != Background.Unset) base.background else fill.background,
            fontFamily = base.fontFamily ?: fill.fontFamily,
            fontSize = base.fontSize ?: fill.fontSize,
            weight = base.weight ?: fill.weight,
            italic = base.italic ?: fill.italic,
            underline = base.underline ?: fill.underline,
            // Carry whichever side's color actually won above, so a skin-tracked base color survives the
            // fold instead of applyBaseStyle nulling it out.
            textColorRef = if (base.textColor != null) base.textColorRef else fill.textColorRef,
            backgroundRef = if (base.background != Background.Unset) base.backgroundRef else fill.backgroundRef,
        )
    return copy(presets = presets - "default", settings = settings.applyBaseStyle(merged)) to true
}

private fun CharacterConfig.withGeneratedIds(): Pair<CharacterConfig, Boolean> {
    var changed = false

    fun <T> List<T>.fillMissingIds(
        getId: (T) -> String?,
        withId: (T, String) -> T,
    ): List<T> =
        map { item ->
            if (getId(item).isNullOrBlank()) {
                changed = true
                withId(item, Uuid.random().toString())
            } else {
                item
            }
        }
    return copy(
        highlights = highlights.fillMissingIds({ it.id }, { item, id -> item.copy(id = id) }),
        names = names.fillMissingIds({ it.id }, { item, id -> item.copy(id = id) }),
        ignores = ignores.fillMissingIds({ it.id }, { item, id -> item.copy(id = id) }),
        aliases = aliases.fillMissingIds({ it.id }, { item, id -> item.copy(id = id) }),
        alterations = alterations.fillMissingIds({ it.id }, { item, id -> item.copy(id = id) }),
        actions = actions.fillMissingIds({ it.id }, { item, id -> item.copy(id = id) }),
    ) to changed
}
