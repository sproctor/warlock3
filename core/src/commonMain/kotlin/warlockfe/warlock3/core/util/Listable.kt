package warlockfe.warlock3.core.util

import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path

/**
 * Whether what is in [directory], which exists, can be listed.
 *
 * Asked separately because on the JVM [FileSystem.list] does not say: a directory we are not allowed
 * to read comes back as an empty one. For a caller to whom a file that is gone means something, like
 * one that deletes its other copy, those two must not look the same.
 */
internal expect fun isListable(directory: Path): Boolean
