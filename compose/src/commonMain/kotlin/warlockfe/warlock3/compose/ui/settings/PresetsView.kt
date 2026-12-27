package warlockfe.warlock3.compose.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import warlockfe.warlock3.compose.components.DEFAULT_PANEL_SCALE
import warlockfe.warlock3.compose.components.FontPickerDialog
import warlockfe.warlock3.compose.components.GENERIC_SAMPLE
import warlockfe.warlock3.compose.components.MAX_PANEL_SCALE
import warlockfe.warlock3.compose.components.MIN_PANEL_SCALE
import warlockfe.warlock3.compose.components.PANEL_SCALE_HELP
import warlockfe.warlock3.compose.components.PANEL_SCALE_STEP
import warlockfe.warlock3.compose.components.StyleChip
import warlockfe.warlock3.compose.components.StyleSample
import warlockfe.warlock3.compose.components.TextStyleEditor
import warlockfe.warlock3.compose.components.backgroundLabel
import warlockfe.warlock3.compose.components.fontLabel
import warlockfe.warlock3.compose.components.formatPanelScale
import warlockfe.warlock3.compose.components.sampleFor
import warlockfe.warlock3.compose.components.toFontConfig
import warlockfe.warlock3.compose.shim.WarlockBackHandler
import warlockfe.warlock3.compose.shim.WarlockHeading
import warlockfe.warlock3.compose.shim.WarlockOutlinedButton
import warlockfe.warlock3.compose.shim.WarlockScrollableColumn
import warlockfe.warlock3.compose.shim.WarlockSecondaryText
import warlockfe.warlock3.compose.shim.WarlockText
import warlockfe.warlock3.compose.util.LocalDarkTheme
import warlockfe.warlock3.compose.util.LocalSkin
import warlockfe.warlock3.compose.util.toColorPalette
import warlockfe.warlock3.compose.util.toPresets
import warlockfe.warlock3.core.client.GameCharacter
import warlockfe.warlock3.core.text.Background
import warlockfe.warlock3.core.text.FontConfig
import warlockfe.warlock3.core.text.ResolvedStyle
import warlockfe.warlock3.core.text.StyleEditorModel
import warlockfe.warlock3.core.text.StyleLayer
import warlockfe.warlock3.core.text.WarlockStyle
import warlockfe.warlock3.core.text.resolve
import warlockfe.warlock3.core.text.resolveRefs
import warlockfe.warlock3.core.text.styleEditorModel
import warlockfe.warlock3.core.text.toLayer
import kotlin.math.roundToInt

/** An entry in the presets master list: the base "default text", or one of the named style presets. */
private sealed interface PresetItem {
    data object Base : PresetItem

    data class Named(
        val name: String,
    ) : PresetItem
}

private fun PresetItem.label(): String =
    when (this) {
        PresetItem.Base -> "Default text"
        is PresetItem.Named -> name.replaceFirstChar { it.uppercase() }
    }

/** The editor preview's sample: the in-game line this preset styles, so the preview reads like real output. */
private fun PresetItem.sample(): StyleSample =
    when (this) {
        PresetItem.Base -> GENERIC_SAMPLE
        is PresetItem.Named -> sampleFor(name)
    }

/**
 * The Appearance -> Presets page: a Global/character scope selector over a master list of the base
 * "default text" plus the named presets (each drawn in its own resolved style), drilling in to the
 * shared [TextStyleEditor] for the selected scope. Also hosts the character's monospace font,
 * which is not part of any style layer.
 */
@Composable
fun PresetsView(
    viewModel: PresetsViewModel,
    characters: List<GameCharacter>,
    modifier: Modifier = Modifier,
) {
    val selectedCharacter by viewModel.currentCharacter.collectAsState()
    var selectedItem by remember { mutableStateOf<PresetItem?>(null) }
    WarlockBackHandler(enabled = selectedItem != null) { selectedItem = null }

    // null character = the Global (all-characters) scope; edits then target the global layer.
    val editingCharacterId = selectedCharacter?.id

    val skin = LocalSkin.current
    val isDark = LocalDarkTheme.current
    val skinLayers = remember(skin, isDark) { skin.toPresets(isDark).mapValues { it.value.toLayer() } }
    val skinBase = remember(skin, isDark) { skin.toPresets(isDark)["default"]?.toLayer() ?: StyleLayer() }

    val charPresets by viewModel.characterPresets.collectAsState()
    val globalPresets by viewModel.globalPresets.collectAsState()
    val charBase by viewModel.characterBaseStyle.collectAsState()
    val globalBase by viewModel.globalBaseStyle.collectAsState()
    val monoFont by viewModel.monoFont.collectAsState()
    val panelFont by viewModel.panelFont.collectAsState()
    val panelScale by viewModel.panelScale.collectAsState()

    // The skin's named-color palette, and the user layers with their skin-referenced colors resolved
    // against it (the ref is kept, so the editor can still show a color as skin-tracked).
    val palette = remember(skin, isDark) { skin.toColorPalette(isDark) }
    val charBaseR = charBase.resolveRefs(palette)
    val globalBaseR = globalBase.resolveRefs(palette)
    val charPresetsR = charPresets.mapValues { it.value.resolveRefs(palette) }
    val globalPresetsR = globalPresets.mapValues { it.value.resolveRefs(palette) }

    fun modelFor(item: PresetItem): StyleEditorModel =
        when (item) {
            PresetItem.Base -> {
                styleEditorModel(
                    characterLayer = if (editingCharacterId != null) charBaseR else null,
                    globalLayer = globalBaseR,
                    skinLayer = skinBase,
                )
            }

            is PresetItem.Named -> {
                styleEditorModel(
                    characterLayer = if (editingCharacterId != null) (charPresetsR[item.name] ?: StyleLayer()) else null,
                    globalLayer = globalPresetsR[item.name] ?: StyleLayer(),
                    skinLayer = skinLayers[item.name] ?: StyleLayer(),
                )
            }
        }

    fun save(
        item: PresetItem,
        layer: StyleLayer,
    ) {
        when (item) {
            PresetItem.Base -> viewModel.saveBaseStyle(layer)
            is PresetItem.Named -> viewModel.savePresetLayer(item.name, layer)
        }
    }

    // The effective game window background (the resolved base background) that the list chips and the
    // editor preview composite against - never the settings panel surface.
    val baseLayers =
        listOfNotNull(
            charBaseR.takeIf { editingCharacterId != null },
            globalBaseR,
            skinBase,
        )
    val windowBackground = resolvedWindowBackground(baseLayers)

    // The full cascade for an item, edit scope first: how it renders over the base, so unset attributes
    // inherit the base as in game.
    fun chipStack(item: PresetItem): List<StyleLayer> =
        when (item) {
            PresetItem.Base -> {
                baseLayers
            }

            is PresetItem.Named -> {
                listOfNotNull(
                    (charPresetsR[item.name] ?: StyleLayer()).takeIf { editingCharacterId != null },
                    globalPresetsR[item.name] ?: StyleLayer(),
                    skinLayers[item.name] ?: StyleLayer(),
                ) + baseLayers
            }
        }

    fun chipStyle(item: PresetItem): ResolvedStyle = resolve(chipStack(item))

    // What the background would fall back to if the edited scope unset it (the layers below it).
    fun inheritedBackground(item: PresetItem): Background = resolve(chipStack(item).drop(1)).background

    SettingsListScaffold(
        selectedCharacter = selectedCharacter,
        characters = characters,
        onSelectCharacter = viewModel::selectCharacter,
        modifier = modifier.fillMaxSize(),
    ) {
        val current = selectedItem
        if (current == null) {
            // The whole page scrolls, not just the presets: the rows above them are taller than a short
            // window on their own.
            WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // Base text and the monospace font stand apart from the named presets: they get their own
                // "Base" heading above, matching the "Presets" heading below, rather than sitting in the list.
                WarlockHeading("Base")
                Spacer(Modifier.height(8.dp))
                PresetListRow(PresetItem.Base, chipStyle(PresetItem.Base), windowBackground) { selectedItem = PresetItem.Base }
                FontRow(
                    label = "Monospace font",
                    font = monoFont,
                    monospaceOnly = true,
                    onSave = viewModel::saveMonoFont,
                )
                // Panel windows are widget chrome rather than prose, so they get their own font and their
                // own geometry scale instead of following the base text style above.
                FontRow(
                    label = "Panel font",
                    font = panelFont,
                    monospaceOnly = false,
                    onSave = viewModel::savePanelFont,
                )
                PanelScaleRow(
                    scale = panelScale,
                    onSave = viewModel::savePanelScale,
                )
                Spacer(Modifier.height(16.dp))
                WarlockHeading("Presets")
                Spacer(Modifier.height(8.dp))
                WarlockStyle.presets.forEach { style ->
                    val item = PresetItem.Named(style.name)
                    PresetListRow(item, chipStyle(item), windowBackground) { selectedItem = item }
                }
            }
        } else {
            val model = modelFor(current)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WarlockOutlinedButton(onClick = { selectedItem = null }, text = "< Back")
                WarlockText(current.label())
            }
            Spacer(Modifier.height(12.dp))
            WarlockScrollableColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                TextStyleEditor(
                    sourced = model.sourced,
                    sample = model.sample,
                    editScope = model.editScope,
                    editLayer = model.editLayer,
                    onSave = { save(current, it) },
                    windowBackground = windowBackground,
                    inheritedBackground = inheritedBackground(current),
                    palette = palette,
                    sampleLine = current.sample(),
                    baseStyle = resolve(baseLayers),
                )
            }
        }
    }
}

/**
 * A master-list row: the honest style chip, the item's label in normal (always-legible) UI color - never
 * its own style - and a muted trailing background label.
 */
@Composable
private fun PresetListRow(
    item: PresetItem,
    resolved: ResolvedStyle,
    windowBackground: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StyleChip(resolved = resolved, windowBackground = windowBackground)
        WarlockText(item.label(), modifier = Modifier.weight(1f))
        WarlockSecondaryText(backgroundLabel(resolved.background))
    }
}

/** One of the character's standalone fonts (monospace, panel), which stand apart from the style layers. */
@Composable
private fun FontRow(
    label: String,
    font: FontConfig?,
    monospaceOnly: Boolean,
    onSave: (FontConfig?) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    if (editing) {
        FontPickerDialog(
            current = font,
            monospaceOnly = monospaceOnly,
            onCloseRequest = { editing = false },
            onSaveClick = {
                onSave(it.toFontConfig())
                editing = false
            },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WarlockText(label, modifier = Modifier.width(120.dp))
        WarlockOutlinedButton(onClick = { editing = true }, text = font.fontLabel())
    }
}

/**
 * The character's panel scale. Panels are the only windows the game lays out in pixels, and it sizes
 * those for Wrayth's grid, so this is the knob for buying room without changing the text size.
 */
@Composable
private fun PanelScaleRow(
    scale: Float?,
    onSave: (Float?) -> Unit,
) {
    val current = scale ?: DEFAULT_PANEL_SCALE

    fun step(delta: Float) {
        val next = ((current + delta) * 10f).roundToInt() / 10f
        onSave(next.coerceIn(MIN_PANEL_SCALE, MAX_PANEL_SCALE))
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        // Wraps on a phone, which is too narrow for all of it on one line.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            WarlockText("Panel scale", modifier = Modifier.width(120.dp))
            // One item, so the value never wraps away from the buttons that step it.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WarlockOutlinedButton(onClick = { step(-PANEL_SCALE_STEP) }, text = "-")
                WarlockText(formatPanelScale(current), modifier = Modifier.width(48.dp))
                WarlockOutlinedButton(onClick = { step(PANEL_SCALE_STEP) }, text = "+")
            }
            WarlockOutlinedButton(onClick = { onSave(null) }, text = "Reset")
        }
        WarlockSecondaryText(
            PANEL_SCALE_HELP,
            modifier = Modifier.padding(start = 128.dp, top = 4.dp),
        )
    }
}
