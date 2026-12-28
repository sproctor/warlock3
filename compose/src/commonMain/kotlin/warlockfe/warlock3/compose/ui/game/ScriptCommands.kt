package warlockfe.warlock3.compose.ui.game

import warlockfe.warlock3.core.client.WarlockAction
import warlockfe.warlock3.core.client.WarlockClient
import warlockfe.warlock3.core.prefs.repositories.ScriptDirRepository
import warlockfe.warlock3.core.script.ScriptRepositoryException
import warlockfe.warlock3.core.script.ScriptRepositoryManager
import warlockfe.warlock3.core.script.ScriptUpdate
import warlockfe.warlock3.core.text.StyledString
import warlockfe.warlock3.core.text.WarlockStyle

/** The client's `/script` command: downloading scripts from repositories, updating them, and the list of repositories. */
internal class ScriptCommands(
    private val client: WarlockClient,
    private val repositories: ScriptRepositoryManager,
    private val scriptDirRepository: ScriptDirRepository,
) {
    /** Runs `/script [arguments]`. */
    suspend fun run(arguments: String?) {
        val words = arguments?.split(' ')?.filter { it.isNotEmpty() }.orEmpty()
        val rest = words.drop(1)
        try {
            when (words.firstOrNull()?.lowercase()) {
                "list" -> list()
                "search" -> search(rest.joinToString(" "))
                "install" -> install(rest)
                "update" -> update(rest)
                "remove" -> remove(rest)
                "repo" -> repo(rest)
                "autoupdate" -> autoUpdate(rest)
                else -> USAGE.forEach { say(it) }
            }
        } catch (e: ScriptRepositoryException) {
            e.message.lines().forEach { complain(it) }
        }
    }

    private suspend fun list() {
        val installed = repositories.installed()
        if (installed.isEmpty()) {
            print(StyledString("You haven't downloaded any scripts. ") + link("See what there is", "/script search"))
            return
        }
        say("Downloaded scripts:")
        installed.forEach { script ->
            print(
                StyledString("  ${script.name} - ${script.repository.label} ") + link("update", "/script update ${script.name}") +
                    StyledString(" ") + link("remove", "/script remove ${script.name}"),
            )
        }
    }

    private suspend fun search(text: String) {
        val available = repositories.available()
        val installed = repositories.installed().map { it.name to it.repository }
        val found =
            available.scripts.filter {
                it.name.contains(
                    text,
                    ignoreCase = true,
                ) || it.description.contains(text, ignoreCase = true)
            }
        found.forEach { script ->
            val about = script.description.lineSequence().first()
            val line = "  ${script.name} - " + (if (about.isEmpty()) "" else "$about ") + "(${script.repository.label}) "
            print(
                StyledString(line) +
                    if (script.name to script.repository in installed) {
                        StyledString("downloaded")
                    } else {
                        link("install", "/script install ${script.name} from ${script.repository.label}")
                    },
            )
        }
        available.problems.forEach { complain(it) }
        if (found.isEmpty() && available.problems.isEmpty()) say("No scripts found.")
    }

    private suspend fun install(words: List<String>) {
        val from =
            when {
                words.size == 1 -> null
                words.size == 3 && words[1].equals("from", ignoreCase = true) -> words[2]
                else -> return complain("Usage: /script install <name> [from <repository>]")
            }
        val install =
            repositories.install(words[0], from) { repository, bytes ->
                say("Downloading ${words[0]} from ${repository.label} (${formatSize(bytes)})...")
            }
        say("Downloaded ${install.name}. Run it by its name, like any other script.")
        install.keptChanges.forEach { say("Your changed version is kept in $it") }
        val dirs = scriptDirRepository.getUserScriptDirs(client.characterId.value.orEmpty())
        repositories.shadowing(install.name, dirs)?.let {
            complain("You have a script of your own with that name, $it, which is run instead.")
        }
    }

    private suspend fun update(words: List<String>) {
        if (words.isEmpty() && repositories.installed().isEmpty()) return say("You haven't downloaded any scripts.")
        say("Checking for updates...")
        val updates = repositories.update(words)
        updates.forEach { update ->
            when (update) {
                is ScriptUpdate.Updated -> say("Updated ${update.name}.")
                is ScriptUpdate.Failed -> complain("${update.name} was not updated: ${update.reason}.")
                is ScriptUpdate.UpToDate -> if (words.isNotEmpty()) say("${update.name} is up to date.")
            }
        }
        if (words.isEmpty() && updates.all { it is ScriptUpdate.UpToDate }) say("Your scripts are up to date.")
    }

    private suspend fun remove(words: List<String>) {
        val name = words.singleOrNull() ?: return complain("Usage: /script remove <name>")
        val kept = repositories.remove(name)
        say("Removed $name.")
        kept.forEach { say("You had changed $it, so it was left there.") }
    }

    private suspend fun repo(words: List<String>) {
        val address = words.getOrNull(1)
        when {
            words.isEmpty() || (words.size == 1 && words[0].equals("list", ignoreCase = true)) -> {
                val list = repositories.repositories()
                say(if (list.isEmpty()) "You have no script repositories." else "Script repositories:")
                list.forEach { say("  ${it.url}") }
            }

            words.size == 2 && address != null && words[0].equals("add", ignoreCase = true) -> {
                val repository = repositories.addRepository(address)
                print(
                    StyledString("Added ${repository.label}. Its scripts are its author's work, not Warlock's: add only ones you trust. ") +
                        link("See what there is", "/script search"),
                )
            }

            words.size == 2 && address != null && words[0].equals("remove", ignoreCase = true) -> {
                val repository = repositories.removeRepository(address)
                say("Removed ${repository.label}. Scripts you downloaded from it are still there, but won't be updated.")
            }

            else -> {
                complain("Usage: /script repo [add <address> | remove <address>]")
            }
        }
    }

    private suspend fun autoUpdate(words: List<String>) {
        when (words.singleOrNull()?.lowercase()) {
            "on" -> repositories.setAutoUpdates(true)
            "off" -> repositories.setAutoUpdates(false)
            else -> if (words.isNotEmpty()) return complain("Usage: /script autoupdate [on | off]")
        }
        say(
            if (repositories.autoUpdates()) {
                "Downloaded scripts are updated each time Warlock starts."
            } else {
                "Downloaded scripts are updated only when you say so, with /script update."
            },
        )
    }

    private fun link(
        text: String,
        command: String,
    ) = StyledString(text, WarlockStyle.Link(WarlockAction.SendCommand(command)))

    private suspend fun print(text: StyledString) = client.print(text)

    private suspend fun say(text: String) = client.print(StyledString(text, WarlockStyle.Echo))

    private suspend fun complain(text: String) = client.print(StyledString(text, WarlockStyle.Error))

    private fun formatSize(bytes: Long): String =
        if (bytes < 1_000_000) "${(bytes + 999) / 1000} KB" else "${bytes / 1_000_000}.${bytes / 100_000 % 10} MB"

    private companion object {
        val USAGE =
            listOf(
                "/script list - the scripts you have downloaded",
                "/script search [text] - the scripts you can download",
                "/script install <name> [from <repository>] - download a script",
                "/script update [name] - update one script, or all of them",
                "/script remove <name> - remove a downloaded script",
                "/script repo [add <address> | remove <address>] - where scripts are downloaded from",
                "/script autoupdate [on | off] - whether to update them each time Warlock starts",
            )
    }
}
