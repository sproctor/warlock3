package warlockfe.warlock3.core.util

/**
 * Parses input into a list of strings
 *   an argument can be in quotes to have spaces in the argument, or to be empty
 */
fun parseArguments(input: String): List<String> {
    val result = mutableListOf<String>()
    var inQuotes = false
    var hasQuotes = false
    var inEscape = false
    val current = StringBuilder()
    for (i in input.indices) {
        // If this character is escaped, add it without looking
        if (inEscape) {
            inEscape = false
            current.append(input[i])
            continue
        }
        when (val c = input[i]) {
            '\\' -> {
                inEscape = true
            }

            // escape the next character, \ isn't added to result
            ' ' -> {
                if (inQuotes) {
                    current.append(c)
                } else if (current.isNotEmpty() || hasQuotes) {
                    result += current.toString()
                    current.clear()
                    hasQuotes = false
                }
            }

            '"' -> {
                inQuotes = !inQuotes
                hasQuotes = true
            }

            else -> {
                current.append(c)
            }
        }
    }
    if (current.isNotEmpty() || hasQuotes) {
        result += current.toString()
    }
    return result
}

/**
 * Parses input, returning the position of the first unescaped/unquoted space
 */
fun findArgumentBreak(input: String): Int {
    var inQuotes = false
    var inEscape = false
    for (i in input.indices) {
        // If this character is escaped, skip it
        if (inEscape) {
            inEscape = false
            continue
        }
        when (input[i]) {
            '\\' -> {
                inEscape = true
            }

            // escape the next character
            ' ' -> {
                if (!inQuotes) {
                    return i
                }
            }

            '"' -> {
                inQuotes = !inQuotes
            }
        }
    }
    return -1
}
