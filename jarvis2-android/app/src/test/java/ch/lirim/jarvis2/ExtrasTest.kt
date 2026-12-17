package ch.lirim.jarvis2

import org.junit.Assert.assertEquals
import org.junit.Test

class ExtrasTest {
    @Test fun recipePlaceholdersAreFilled() {
        val steps: List<JMap> = listOf(
            jobj("werkzeug" to "text_eingeben", "text" to "{person}"),
            jobj("werkzeug" to "text_eingeben", "text" to "Hallo {name}, {nachricht}", "absenden" to true),
        )
        val out = Recipes.fill(steps, jobj("person" to "Lorenzen", "nachricht" to "wie geht's?"))
        assertEquals("Lorenzen", out[0].str("text"))
        assertEquals("Hallo {name}, wie geht's?", out[1].str("text"))
        assertEquals(true, out[1]["absenden"])
    }

    @Test fun extraImagesAreSent() {
        val host = object : ToolHost {
            override fun tools(): List<JMap> = listOf(jobj("name" to "pdf", "description" to "", "inputSchema" to jobj("type" to "object")))
            override fun call(name: String, args: JMap) = ToolResult("Seiten", "A", moreImages = listOf("B", "C"))
        }
        val server = McpServer(0, { "/mcp/x" }, host)
        val r = Json.obj(server.handleRpc("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"pdf","arguments":{}}}"""))
        val content = r.obj("result")!!.objs("content")
        assertEquals(4, content.size)
        assertEquals("C", content[3].str("data"))
    }
}
