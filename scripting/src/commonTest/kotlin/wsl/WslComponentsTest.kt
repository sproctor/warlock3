package warlockfe.warlock3.scripting.wsl

import kotlinx.coroutines.test.runTest
import warlockfe.warlock3.core.text.StyledString
import kotlin.test.Test
import kotlin.test.assertEquals

class WslComponentsTest {
    @Test
    fun roomObjsComponentReadsAsPlainText() =
        runTest {
            val roomObjs = "You also see an Elven fisher that is lying down."
            val client =
                object : FakeWarlockClient() {
                    override fun getComponent(name: String): StyledString? = if (name == "room objs") StyledString(roomObjs) else null
                }
            val context =
                buildTestContext(
                    scope = backgroundScope,
                    lines = parseScript("echo %{ %components[\"room objs\"] }"),
                    client = client,
                )

            context.runToCompletion()

            assertEquals(roomObjs, client.printed.single().toText())
        }
}
