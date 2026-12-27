package warlockfe.warlock3.core.script

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The addresses a repository can be given by, and what an index may say. */
class ScriptRepositoryTest {
    @Test
    fun aGitHubRepositoryIsReadFromItsDefaultBranch() {
        listOf(
            "WarlockFE/scripts",
            "https://github.com/WarlockFE/scripts",
            "https://github.com/WarlockFE/scripts/",
            "https://www.github.com/WarlockFE/scripts.git",
        ).forEach { text ->
            val repository = ScriptRepository.parse(text)
            assertEquals("https://github.com/WarlockFE/scripts", repository.url)
            assertEquals("WarlockFE/scripts", repository.label)
            assertEquals("https://raw.githubusercontent.com/WarlockFE/scripts/HEAD/lib/map.lua", repository.fileUrl("lib/map.lua"))
        }
        assertEquals(ScriptRepository.parse("WarlockFE/scripts"), ScriptRepository.parse("warlockfe/Scripts"))
        assertEquals(ScriptRepository.parse("WarlockFE/scripts").url, ScriptRepository.parse(ScriptRepository.DEFAULT_URL).url)
    }

    @Test
    fun aGitHubBranchIsARepositoryOfItsOwn() {
        val branch = ScriptRepository.parse("https://github.com/WarlockFE/scripts/tree/next/maps")

        assertEquals("WarlockFE/scripts@next/maps", branch.label)
        assertEquals("https://raw.githubusercontent.com/WarlockFE/scripts/next/maps/a.lua", branch.fileUrl("a.lua"))
        assertNotEquals(ScriptRepository.parse("WarlockFE/scripts"), branch)
        assertNotEquals(ScriptRepository.parse("WarlockFE/scripts").directoryName, branch.directoryName)
        assertEquals(branch, ScriptRepository.parse(branch.url))
    }

    @Test
    fun anyHttpsFolderWillDo() {
        val repository = ScriptRepository.parse("https://example.com/my/scripts/warlock-scripts.json")

        assertEquals("https://example.com/my/scripts", repository.url)
        assertEquals("https://example.com/my/scripts/a.lua", repository.fileUrl("a.lua"))
        assertTrue(repository.directoryName.matches(Regex("example-com-my-scripts-[0-9a-f]{8}")))
        // The user's own machine needs no https, for trying a repository out.
        assertEquals("http://localhost:8000", ScriptRepository.parse("http://localhost:8000/").url)
    }

    @Test
    fun anythingElseIsRefused() {
        listOf(
            "",
            "scripts",
            "http://example.com/scripts",
            "ftp://example.com/scripts",
            "file:///etc",
            "https://github.com/WarlockFE",
            "https://github.com/WarlockFE/scripts/blob/main/scripts/go2.lua",
            "https://github.com/WarlockFE/scripts/tree/../../other",
            "https://user:secret@example.com/scripts",
            "https://example.com/scripts?token=1",
        ).forEach { text ->
            assertFailsWith<ScriptRepositoryException>(text) { ScriptRepository.parse(text) }
        }
    }

    private val hash = "0".repeat(64)

    private fun index(
        file: String,
        listed: String = file,
    ) = """{"format":1,"scripts":[{"file":"$file"}],"files":{"$listed":{"sha256":"$hash"}}}"""

    @Test
    fun anIndexNamesFilesInsideItsOwnFolderOnly() {
        assertEquals(
            "go2",
            ScriptIndex
                .parse(index("scripts/go2.lua"))
                .scripts
                .single()
                .name,
        )
        listOf(
            "../go2.lua",
            "scripts/../../go2.lua",
            "/go2.lua",
            "scripts//go2.lua",
            ".hidden.lua",
            "scripts\\\\..\\\\go2.lua",
            "C:/go2.lua",
            "go2.lua.",
        ).forEach { path ->
            assertFailsWith<ScriptRepositoryException>(path) { ScriptIndex.parse(index(path)) }
        }
    }

    @Test
    fun anIndexThatDoesNotHoldTogetherIsRefused() {
        assertFailsWith<ScriptRepositoryException> { ScriptIndex.parse("not json") }
        assertFailsWith<ScriptRepositoryException> { ScriptIndex.parse(index("a.lua", listed = "b.lua")) }
        // Where scripts are not looked for.
        assertFailsWith<ScriptRepositoryException> { ScriptIndex.parse(index("lib/a.lua")) }
        assertFailsWith<ScriptRepositoryException> { ScriptIndex.parse(index("a.lua").replace(hash, "abc")) }
        assertFailsWith<ScriptRepositoryException> {
            ScriptIndex.parse("""{"format":1,"files":{"a.lua":{"sha256":"$hash"},"A.lua":{"sha256":"$hash"}}}""")
        }
        val newer = assertFailsWith<ScriptRepositoryException> { ScriptIndex.parse("""{"format":2}""") }
        assertEquals("it needs a newer version of Warlock", newer.message)
    }
}
