package warlockfe.warlock3.compose.macros

import androidx.compose.ui.input.key.Key

/**
 * Keys that Compose has no constant for, or whose constant does not match what the platform sends.
 * These take precedence over the names in [KeyboardKeyMappings].
 *
 * Every platform must define the same names wherever [KeyboardKeyMappings] does not, even for a key it
 * never sends: macros sync between machines, and one with an unknown name cannot be edited or deleted.
 */
internal expect val platformKeyMap: Map<String, Key>
