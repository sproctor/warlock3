package warlockfe.warlock3.scripting.wsl

class WslFrame(
    startLine: Int,
) {
    private var currentLine = -1
    val lineNumber: Int
        get() = currentLine + 1
    private var nextLine = startLine
    private val localVariables = mutableMapOf<String, WslValue>()

    fun nextLine(): Int {
        enterLine(nextLine)
        return currentLine
    }

    fun enterLine(index: Int) {
        currentLine = index
        nextLine = index + 1
    }

    fun goto(index: Int) {
        nextLine = index
    }

    fun setVariable(
        name: String,
        value: WslValue,
    ) {
        localVariables[name] = value
    }

    fun deleteVariable(name: String) {
        localVariables -= name
    }

    fun lookupVariable(name: String): WslValue? = localVariables[name]
}
