package warlockfe.warlock3.scripting.util

import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path

val Path.extension: String
    get() = name.substringAfterLast('.')

val Path.nameWithoutExtension: String
    get() = name.substringBeforeLast('.')

/**
 * The file a script means by the sound [name]: for a relative name, the one beside the script, in
 * [scriptDir], when there is one; otherwise [name] as given, for the sound player to look for.
 * [scriptDir] is null for a script run from a string.
 */
internal fun scriptSoundFile(
    fileSystem: FileSystem,
    scriptDir: Path?,
    name: String,
): String {
    // An absolute name is joined onto nothing: Path(dir, "/x") would look for dir/x first.
    val beside = scriptDir?.takeUnless { Path(name).isAbsolute }?.let { Path(it, name) }
    return if (beside != null && fileSystem.exists(beside)) beside.toString() else name
}
