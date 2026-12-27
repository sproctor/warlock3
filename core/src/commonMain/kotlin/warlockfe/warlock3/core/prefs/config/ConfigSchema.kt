package warlockfe.warlock3.core.prefs.config

import dev.eav.tomlkt.TomlComment
import dev.eav.tomlkt.TomlInline
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import warlockfe.warlock3.core.text.FontConfig
import warlockfe.warlock3.core.text.WarlockColor
import warlockfe.warlock3.core.text.isUnspecified
import warlockfe.warlock3.core.util.toWarlockColor

/**
 * Serializes a [WarlockColor] as a human-friendly hex string (e.g. "#ffff0000", in AARRGGBB order)
 * or the literal "default" for an unspecified color. This is what makes the on-disk config files
 * pleasant to hand-edit, instead of exposing the raw packed argb long.
 */
object WarlockColorAsHexSerializer : KSerializer<WarlockColor> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("WarlockColor", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: WarlockColor,
    ) {
        val text =
            if (value.isUnspecified()) {
                "default"
            } else {
                // Pad to a full 8 hex digits so the alpha channel always round-trips.
                "#" + value.argb.toString(16).padStart(8, '0')
            }
        encoder.encodeString(text)
    }

    override fun deserialize(decoder: Decoder): WarlockColor {
        val text = decoder.decodeString()
        return if (text.isEmpty() || text == "default") {
            WarlockColor.Unspecified
        } else {
            text.toWarlockColor() ?: WarlockColor.Unspecified
        }
    }
}

/**
 * The root of a per-character config file (or `global.toml`). Holds the human-editable
 * highlights, names, and variables that previously lived in the SQLite database.
 *
 * Field order matters for TOML output: the scalar [character] is emitted first, the
 * array-of-tables sections next, and the [variables] table last.
 */
@Serializable
data class CharacterConfig(
    @TomlComment("Character id this file applies to ('global' means shared by all characters). Do not change.")
    val character: String = "",
    val highlights: List<HighlightConfig> = emptyList(),
    val names: List<NameConfig> = emptyList(),
    val ignores: List<IgnoreConfig> = emptyList(),
    val aliases: List<AliasConfig> = emptyList(),
    val alterations: List<AlterationConfig> = emptyList(),
    // The pool of user-defined action buttons, and the ids of the actions shown on the game-screen
    // button bar (in order). Both live in actions.toml.
    val toolbar: List<String> = emptyList(),
    val actions: List<ActionConfig> = emptyList(),
    val variables: Map<String, String> = emptyMap(),
    // Keyed by key-combo string (e.g. "ctrl alt f1"); value is the macro action.
    val macros: Map<String, String> = emptyMap(),
    // Keyed by preset id (e.g. "speech", "bold"); the default styles still come from the skin.
    val presets: Map<String, PresetStyleConfig> = emptyMap(),
    // Keyed by progress-bar id (e.g. "health", "mana").
    val progressBars: Map<String, ProgressBarConfig> = emptyMap(),
    // Keyed by window name; holds the styling half of the window settings (geometry stays in SQLite).
    val windows: Map<String, WindowStyleConfig> = emptyMap(),
    val settings: CharacterSettingsConfig = CharacterSettingsConfig(),
)

@Serializable
data class AliasConfig(
    val id: String? = null,
    val pattern: String = "",
    val replacement: String = "",
)

/**
 * One action button in the flat per-character pool. A leaf has a [script] (a WSL script run when the
 * button is pressed) and no children; a group has [children] (ids of other actions in the pool, shown
 * as a drill-down menu) and no script. Give an action a stable [id] when hand-editing if anything
 * references it from `toolbar` or another action's `children`; the Settings UI assigns ids itself.
 */
@Serializable
data class ActionConfig(
    val id: String? = null,
    val name: String = "",
    @TomlComment("WSL script run when pressed (a leaf). Omit and set 'children' for a group.")
    val script: String? = null,
    @TomlComment("Ids of the child actions shown when this group is pressed. Omit for a leaf.")
    val children: List<String> = emptyList(),
)

@Serializable
data class IgnoreConfig(
    val id: String? = null,
    val pattern: String = "",
    val isRegex: Boolean = false,
    @TomlComment("Text match mode: \"contains\", \"word\" (whole word), or \"line\" (entire line). Ignored for regex.")
    val mode: String = "contains",
    val ignoreCase: Boolean = false,
)

@Serializable
data class AlterationConfig(
    val id: String? = null,
    val pattern: String = "",
    val sourceStream: String? = null,
    val destinationStream: String? = null,
    val result: String? = null,
    val ignoreCase: Boolean = false,
    val keepOriginal: Boolean = false,
)

@Serializable
data class PresetStyleConfig(
    @Serializable(WarlockColorAsHexSerializer::class)
    val textColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val backgroundColor: WarlockColor = WarlockColor.Unspecified,
    // Tri-state: null = inherit, true/false = an explicit set-here override. Older files that predate
    // the tri-state cascade wrote `false` for "inherit"; that still round-trips as "inherit" (see
    // StyleDefinition.toLayer).
    val entireLine: Boolean? = null,
    val bold: Boolean = false,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val monospace: Boolean? = null,
    // Per-item font override and explicit text weight (bold is weight 700; a non-700 weight is written
    // here instead of `bold`). Null = inherit. Added for the appearance-model rewrite; older files omit
    // them and default to inherit.
    val weight: Int? = null,
    val fontFamily: String? = null,
    val fontSize: Float? = null,
    // Skin-palette slot a color references (so it tracks the skin); null = the color above is a literal.
    val textColorRef: String? = null,
    val backgroundColorRef: String? = null,
)

@Serializable
data class ProgressBarConfig(
    @Serializable(WarlockColorAsHexSerializer::class)
    val barColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val backgroundColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val textColor: WarlockColor = WarlockColor.Unspecified,
    val fontFamily: String? = null,
    val fontSize: Float? = null,
    val fontWeight: Int? = null,
)

@Serializable
data class WindowStyleConfig(
    @Serializable(WarlockColorAsHexSerializer::class)
    val textColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val backgroundColor: WarlockColor = WarlockColor.Unspecified,
    // Per-window font overrides. When set they replace the character's default/monospace fonts for
    // this window only; null means "use the character default".
    @TomlInline
    val font: FontConfig? = null,
    @TomlInline
    val monoFont: FontConfig? = null,
    // Panel windows only: overrides the character-wide panel scale for this window. Multiplies the
    // pixel-sized widget geometry the game sends, never the font. Null = use the character's scale.
    val scale: Float? = null,
    val nameFilter: Boolean = false,
    // Set when the user closes the window, and cleared when they ask for it back. It keeps a window
    // the user does not want from being reopened by the game, which announces its panels with an
    // openDialog on every login. Distinct from "not in the layout": a window that has simply never
    // been placed has no saved location either, and that one the game may open.
    val hidden: Boolean = false,
    // Base text-style flags for the window, edited via the shared appearance style editor. Tri-state
    // (null = inherit) except bold, which mirrors weight == 700 (see PresetStyleConfig).
    val bold: Boolean = false,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    // Explicit text weight; bold is written instead when it's exactly 700 (weight stays null then, same
    // canonicalization as PresetStyleConfig). Null = inherit.
    val weight: Int? = null,
    // Skin-palette slot a color references (so it tracks the skin); null = the color above is a literal.
    val textColorRef: String? = null,
    val backgroundColorRef: String? = null,
)

@Serializable
data class CharacterSettingsConfig(
    val typeahead: Int? = null,
    val scriptCommandPrefix: String? = null,
    // The character-wide base text style — what un-styled game text renders as (the former "default"
    // preset). [defaultFont] is the font/weight half (bold == weight 700); the colors and italic/
    // underline below are the other half. [monoFont] styles monospace-flagged text (e.g. ASCII maps).
    // Any window may override these per-window; unspecified/null/false = inherit (skin, then platform).
    @TomlInline
    val defaultFont: FontConfig? = null,
    @TomlInline
    val monoFont: FontConfig? = null,
    // Panel windows (fixed-layout widgets) don't render prose, so they don't follow [defaultFont];
    // they have their own compact font, and [panelScale] multiplies the pixel-sized widget geometry
    // the game sends for them (never the font, and never percentage-sized widgets). Any panel window
    // may override either per-window. Null = the built-in default.
    @TomlInline
    val panelFont: FontConfig? = null,
    val panelScale: Float? = null,
    @Serializable(WarlockColorAsHexSerializer::class)
    val defaultTextColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val defaultBackgroundColor: WarlockColor = WarlockColor.Unspecified,
    // Tri-state: null = inherit (skin, then platform), true/false = an explicit override.
    val defaultItalic: Boolean? = null,
    val defaultUnderline: Boolean? = null,
    // Skin-palette slots the base colors reference (so they track the skin); null = a literal color.
    val defaultTextColorRef: String? = null,
    val defaultBackgroundColorRef: String? = null,
)

// Per-section file wrappers. Each per-character section is stored in its own file under
// characters/<gameCode>/<name>/ (e.g. highlights.toml, variables.toml); these wrap the section so the
// TOML root is a table. settings.toml uses [CharacterSettingsConfig] directly (its fields are the root).

@Serializable
internal data class HighlightsFile(
    val highlights: List<HighlightConfig> = emptyList(),
)

@Serializable
internal data class NamesFile(
    val names: List<NameConfig> = emptyList(),
)

@Serializable
internal data class IgnoresFile(
    val ignores: List<IgnoreConfig> = emptyList(),
)

@Serializable
internal data class AliasesFile(
    val aliases: List<AliasConfig> = emptyList(),
)

@Serializable
internal data class AlterationsFile(
    val alterations: List<AlterationConfig> = emptyList(),
)

@Serializable
internal data class ActionsFile(
    @TomlComment("Ids of the actions shown on the game-screen button bar, in order.")
    val toolbar: List<String> = emptyList(),
    val actions: List<ActionConfig> = emptyList(),
)

@Serializable
internal data class VariablesFile(
    val variables: Map<String, String> = emptyMap(),
)

@Serializable
internal data class MacrosFile(
    val macros: Map<String, String> = emptyMap(),
)

@Serializable
internal data class PresetsFile(
    val presets: Map<String, PresetStyleConfig> = emptyMap(),
)

@Serializable
internal data class ProgressBarsFile(
    val progressBars: Map<String, ProgressBarConfig> = emptyMap(),
)

@Serializable
internal data class WindowsFile(
    val windows: Map<String, WindowStyleConfig> = emptyMap(),
)

@Serializable
data class HighlightConfig(
    val id: String? = null,
    val pattern: String = "",
    val isRegex: Boolean = false,
    val matchPartialWord: Boolean = false,
    val ignoreCase: Boolean = false,
    val sound: String? = null,
    // Emit styles as an inline array of inline tables (styles = [{ group = 0, ... }]) instead of a
    // nested [[highlights.styles]] sub-section, which is far easier to read and hand-edit.
    @TomlInline
    val styles: List<HighlightStyleConfig> = emptyList(),
)

@Serializable
data class HighlightStyleConfig(
    @TomlComment("Regex capture group this style applies to (0 = the whole match).")
    val group: Int = 0,
    @Serializable(WarlockColorAsHexSerializer::class)
    val textColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val backgroundColor: WarlockColor = WarlockColor.Unspecified,
    val entireLine: Boolean? = null,
    val bold: Boolean = false,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val monospace: Boolean? = null,
    // See PresetStyleConfig: per-item font override + explicit text weight. Null = inherit.
    val weight: Int? = null,
    val fontFamily: String? = null,
    val fontSize: Float? = null,
    // Skin-palette slot a color references (so it tracks the skin); null = the color above is a literal.
    val textColorRef: String? = null,
    val backgroundColorRef: String? = null,
)

@Serializable
data class NameConfig(
    val id: String? = null,
    val text: String = "",
    val sound: String? = null,
    @Serializable(WarlockColorAsHexSerializer::class)
    val textColor: WarlockColor = WarlockColor.Unspecified,
    @Serializable(WarlockColorAsHexSerializer::class)
    val backgroundColor: WarlockColor = WarlockColor.Unspecified,
    val bold: Boolean = false,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val monospace: Boolean? = null,
    // See PresetStyleConfig: per-item font override + explicit text weight. Null = inherit.
    val weight: Int? = null,
    val fontFamily: String? = null,
    val fontSize: Float? = null,
    // Skin-palette slot a color references (so it tracks the skin); null = the color above is a literal.
    val textColorRef: String? = null,
    val backgroundColorRef: String? = null,
)

/**
 * Root of `client.toml`: the client-wide application settings that used to live in the
 * `clientsetting` SQLite table. Enums are stored by their `name` so the file stays readable;
 * window geometry (`width`/`height`) and machine state (`lastUsername`) deliberately stay in SQLite.
 */
@Serializable
data class ClientConfig(
    val theme: String? = null,
    @TomlComment("Desktop compass display style: BUTTONS or ROSE.")
    val compassStyle: String? = null,
    val scrollback: Int? = null,
    val markLinks: Boolean = true,
    val showImages: Boolean = true,
    @TomlComment("When true, prompt lines are hidden from the game windows.")
    val suppressPrompts: Boolean = false,
    val logPath: String? = null,
    val logType: String? = null,
    val logTimestamps: Boolean = true,
    val skinFile: String? = null,
    val releaseChannel: String? = null,
    @TomlComment("Commands shorter than this are not saved to the command history.")
    val minCommandLength: Int? = null,
    @TomlComment("Maximum number of commands kept in the command history. Not exposed in the UI.")
    val historySize: Int? = null,
    @TomlComment("MUD Mobile device token (wlk_...). Treat like a password; it can start billable sessions.")
    val mudMobileToken: String? = null,
    @TomlComment("When true, the last launched connection is reconnected automatically on startup.")
    val autoConnectLastConnection: Boolean = false,
    @TomlComment("How far the global default-macro set has been merged in. Managed automatically; do not edit.")
    val macroDefaultsVersion: Int? = null,
    @TomlComment("Where scripts are downloaded from. When absent, just https://github.com/WarlockFE/scripts.")
    val scriptRepositories: List<String>? = null,
    @TomlComment("When true, downloaded scripts are updated each time Warlock starts.")
    val autoUpdateScripts: Boolean = true,
)

/**
 * Root of `connections.toml`: the human-readable registry of known characters and the saved
 * connection profiles (with per-connection proxy settings folded in). Mostly machine-written, but
 * interesting to read and occasionally hand-edit.
 */
@Serializable
data class ConnectionRegistryConfig(
    val characters: List<CharacterEntry> = emptyList(),
    val connections: List<ConnectionConfig> = emptyList(),
)

@Serializable
data class CharacterEntry(
    val id: String = "",
    val gameCode: String = "",
    val name: String = "",
)

@Serializable
data class ConnectionConfig(
    val id: String = "",
    val name: String = "",
    val username: String = "",
    val gameCode: String = "",
    val character: String = "",
    @TomlComment("When set, the game window shows \"Warlock - <this>\" instead of the character name.")
    val windowTitle: String? = null,
    val proxyEnabled: Boolean = false,
    val proxyLaunchCommand: String? = null,
    val proxyHost: String? = null,
    val proxyPort: String? = null,
    @TomlComment("Played through MUD Mobile's hosted Lich rather than directly to play.net.")
    val mudMobile: Boolean = false,
    val characterCode: String? = null,
    @TomlComment("\"sge\" (a Simutronics game, the default) or \"telnet\" (any MUD reachable by host and port).")
    val protocol: String? = null,
    @TomlComment("Telnet connections: the server to dial, and whether to wrap the connection in TLS.")
    val host: String? = null,
    val port: Int? = null,
    val tls: Boolean = false,
    @TomlComment("Telnet connections: run the script the MUD sends over GMCP (Client.GUI), if it sends one.")
    val acceptScripts: Boolean = true,
)
