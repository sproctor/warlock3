package warlockfe.warlock3.core.script

import io.ktor.http.Url
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import warlockfe.warlock3.core.util.sha256Hex

/** Something about a script repository that stops what the user asked for, with a [message] to show them. */
class ScriptRepositoryException(
    override val message: String,
) : Exception(message)

/**
 * A place scripts are downloaded from: a GitHub repository, or any folder on a web server, with a
 * [ScriptIndex] in it. Made by [parse].
 *
 * @property url the address as it is kept in the settings, and as the user would type it.
 * @property label a short name for messages: `owner/repository` for GitHub.
 */
class ScriptRepository private constructor(
    val url: String,
    val label: String,
    private val baseUrl: String,
) {
    /** The folder this repository's scripts are kept in: its name, made unique by its address. */
    val directoryName: String =
        label.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(60) + "-" + sha256Hex(identity).take(8)

    /** Where the file at [path] in the repository is fetched from. */
    fun fileUrl(path: String): String = "$baseUrl/$path"

    // GitHub's names are the same in any case; paths on other servers may not be.
    private val identity: String
        get() = if (baseUrl.startsWith(GITHUB_RAW)) baseUrl.lowercase() else baseUrl

    override fun equals(other: Any?): Boolean = other is ScriptRepository && other.identity == identity

    override fun hashCode(): Int = identity.hashCode()

    override fun toString(): String = url

    companion object {
        /** The repository every Warlock starts out with. */
        const val DEFAULT_URL = "https://github.com/WarlockFE/scripts"

        private const val GITHUB_RAW = "https://raw.githubusercontent.com/"
        private val OWNER_AND_NAME = Regex("[A-Za-z0-9-]+/[A-Za-z0-9._-]+")
        private val GITHUB =
            Regex(
                "https://(?:www\\.)?github\\.com/([A-Za-z0-9-]+)/([A-Za-z0-9._-]+?)(?:\\.git)?(?:/tree/([A-Za-z0-9._/-]+))?",
                RegexOption.IGNORE_CASE,
            )
        private val WEB = Regex("https?://[^\\s?#@\\\\]+", RegexOption.IGNORE_CASE)

        /**
         * The repository [text] names: `owner/repository` or its page on GitHub, at a branch when
         * the page is `/tree/<branch>`, or the address of the folder an index is in.
         *
         * What is fetched is run, so only over https; the user's own machine is the exception, for
         * trying a repository before publishing it.
         */
        fun parse(text: String): ScriptRepository {
            val address = text.trim().removeSuffix("/" + ScriptIndex.FILE_NAME).trimEnd('/')
            val url = if (OWNER_AND_NAME.matches(address)) "https://github.com/$address" else address
            GITHUB.matchEntire(url)?.let { match ->
                val (owner, name, branch) = match.destructured
                if (".." in branch) throw ScriptRepositoryException("\"$text\" is not the address of a script repository.")
                return ScriptRepository(
                    url = "https://github.com/$owner/$name" + if (branch.isEmpty()) "" else "/tree/$branch",
                    label = "$owner/$name" + if (branch.isEmpty()) "" else "@$branch",
                    baseUrl = "$GITHUB_RAW$owner/$name/${branch.ifEmpty { "HEAD" }}",
                )
            }
            val host = if (WEB.matches(url)) runCatching { Url(url).host }.getOrNull().orEmpty() else ""
            if (host.isEmpty() || host.removePrefix("www.").equals("github.com", ignoreCase = true)) {
                throw ScriptRepositoryException(
                    "\"$text\" is not the address of a script repository. Give owner/repository for one on GitHub, or an https address.",
                )
            }
            if (!url.startsWith("https://", ignoreCase = true) && !MudScriptStore.isLoopback(host)) {
                throw ScriptRepositoryException("Script repositories are only read over https, since what is downloaded is run.")
            }
            return ScriptRepository(url = url, label = url.substringAfter("://"), baseUrl = url)
        }
    }
}

/**
 * What a repository offers, from the [FILE_NAME] at its root: each script with the files it needs,
 * and the SHA-256 of every file. The hashes are how an update is noticed, so nothing has a version
 * number to keep, and how a file that is not the one the index means is refused.
 */
@Serializable
data class ScriptIndex(
    val format: Int,
    val scripts: List<IndexedScript> = emptyList(),
    val files: Map<String, IndexedFile> = emptyMap(),
) {
    companion object {
        const val FILE_NAME = "warlock-scripts.json"

        private const val FORMAT = 1
        private const val MAX_PATH = 200

        // Letters a file name has on every platform, and no name that starts with a dot or ends with one.
        private val PATH_PART = Regex("[A-Za-z0-9_-]([A-Za-z0-9._-]*[A-Za-z0-9_-])?")
        private val SHA256 = Regex("[0-9a-f]{64}")
        private val json = Json { ignoreUnknownKeys = true }

        /** Reads and checks an index, or throws a [ScriptRepositoryException] saying what is wrong with it. */
        fun parse(text: String): ScriptIndex {
            val index =
                try {
                    json.decodeFromString(serializer(), text)
                } catch (e: SerializationException) {
                    throw ScriptRepositoryException("its $FILE_NAME could not be read (${e.message?.lineSequence()?.first()})")
                }
            if (index.format > FORMAT) throw ScriptRepositoryException("it needs a newer version of Warlock")
            index.problem()?.let { throw ScriptRepositoryException("its $FILE_NAME is not valid: $it") }
            return index
        }

        // The files are written to disk under these names, so none may lead out of its folder, and no
        // two may be the same file where case does not count.
        private fun ScriptIndex.problem(): String? {
            files.forEach { (path, file) ->
                if (path.length > MAX_PATH ||
                    !path.split('/').all { PATH_PART.matches(it) }
                ) {
                    return "\"$path\" is not a file name it may use"
                }
                if (!SHA256.matches(file.sha256)) return "$path has no SHA-256"
            }
            files.keys.repeated()?.let { return "$it is listed twice" }
            scripts.forEach { script ->
                if (script.file.substringBeforeLast('/', "") !in setOf("", "scripts")) {
                    return "${script.file} is neither at the top of the repository nor in scripts/"
                }
                script.allFiles.firstOrNull { it !in files }?.let { return "$it is not among its files" }
            }
            return scripts.map { it.name }.repeated()?.let { "it has two scripts named $it" }
        }

        private fun Collection<String>.repeated(): String? {
            val seen = mutableSetOf<String>()
            return firstOrNull { !seen.add(it.lowercase()) }
        }
    }
}

/**
 * One script in an index: the [file] that is run, and the other [files] it needs, such as its
 * libraries, all as paths from the top of the repository.
 */
@Serializable
data class IndexedScript(
    val file: String,
    val description: String = "",
    val files: List<String> = emptyList(),
) {
    /** What the script is run and downloaded by: its file name, without the extension. */
    val name: String
        get() = file.substringAfterLast('/').substringBeforeLast('.')

    val allFiles: Set<String>
        get() = setOf(file) + files
}

@Serializable
data class IndexedFile(
    val sha256: String,
    val size: Long = 0,
)
