package warlockfe.warlock3.core.util

import kotlinx.io.files.Path
import java.io.File

internal actual fun isListable(directory: Path): Boolean = File(directory.toString()).list() != null
