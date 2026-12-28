package warlockfe.warlock3.compose.util

/** Why [pattern] isn't a valid regex, for showing beside the field it was typed in, or null if it is one. */
internal fun regexErrorMessage(pattern: String): String? =
    runCatching { Regex(pattern) }
        .exceptionOrNull()
        // A failure without a message must still count as one: callers read null as valid.
        ?.let { it.message ?: "Invalid regex" }

/**
 * How many groups a match of [pattern] has, counting the whole match as one. An invalid pattern has
 * just that one.
 */
internal fun regexGroupCount(pattern: String): Int =
    // Regex can't be asked directly. The added | makes it match the empty string, and the match can.
    runCatching { Regex("$pattern|").find("")?.groups?.size }.getOrNull() ?: 1
