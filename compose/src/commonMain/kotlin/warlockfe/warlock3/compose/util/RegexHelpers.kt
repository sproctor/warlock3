package warlockfe.warlock3.compose.util

/** Why [pattern] isn't a valid regex, for showing beside the field it was typed in, or null if it is one. */
internal fun regexErrorMessage(pattern: String): String? =
    runCatching { Regex(pattern) }
        .exceptionOrNull()
        // A failure without a message must still count as one: callers read null as valid.
        ?.let { it.message ?: "Invalid regex" }
