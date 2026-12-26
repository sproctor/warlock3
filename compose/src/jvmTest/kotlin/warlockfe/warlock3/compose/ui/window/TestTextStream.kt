package warlockfe.warlock3.compose.ui.window

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import warlockfe.warlock3.compose.util.HighlightIndex
import warlockfe.warlock3.core.util.SoundPlayer

/** A stream with no settings behind it, for composing the real window view in a test. */
internal fun testTextStream(
    scope: CoroutineScope,
    id: String = "main",
) = ComposeTextStream(
    id = id,
    maxLines = 100,
    markLinks = false,
    showImages = false,
    showTimestamps = false,
    suppressPrompts = false,
    highlights = MutableStateFlow(HighlightIndex(emptyList())),
    names = MutableStateFlow(emptyList()),
    ignores = MutableStateFlow(emptyList()),
    alterations = MutableStateFlow(emptyList()),
    presets = MutableStateFlow(emptyMap()),
    monoFont = MutableStateFlow(null),
    soundPlayer =
        object : SoundPlayer {
            override suspend fun playSound(filename: String): String? = null
        },
    workQueue = StreamWorkQueue(scope),
    scope = scope,
)
