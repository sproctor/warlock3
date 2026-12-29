package warlockfe.warlock3.core.util

import kotlinx.io.files.Path

// Here FileSystem.list throws if it cannot list the directory, so there is nothing to add.
internal actual fun isListable(directory: Path): Boolean = true
