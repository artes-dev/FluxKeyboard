package com.flux.foldakey

import com.flux.foldakey.data.DefaultPresets
import com.flux.foldakey.script.FluxScriptEngine
import com.flux.foldakey.script.SandboxScriptHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxScriptEngineTest {

    private val engine = FluxScriptEngine()

    @Test
    fun `executes variables, functions, loops, and editor insert`() {
        val host = SandboxScriptHost(initialText = "")
        val code = """
            fn shout(s) {
                return upper(s) + "!";
            }
            let words = ["flux", "fold"];
            let out = [];
            for (w in words) {
                insert(shout(w) + " ");
            }
        """.trimIndent()
        val result = engine.execute(code, host)
        assertTrue(result.error ?: "", result.success)
        assertEquals("FLUX! FOLD! ", host.editorBuffer)
    }

    @Test
    fun `runs built-in Wrap Selection and Clean URL Paste presets`() {
        val wrapScript = DefaultPresets.defaultScripts.first { it.id == "script-wrap-backticks" }
        val host1 = SandboxScriptHost(initialText = "run flux now", initialSelection = "flux")
        val r1 = engine.execute(wrapScript.code, host1)
        assertTrue(r1.error ?: "", r1.success)
        assertEquals("run `flux` now", host1.editorBuffer)

        val cleanScript = DefaultPresets.defaultScripts.first { it.id == "script-clean-url-paste" }
        val host2 = SandboxScriptHost(
            initialText = "",
            initialClipboard = "https://flux.dev/docs?utm_source=twitter&id=99&fbclid=abc123",
        )
        val r2 = engine.execute(cleanScript.code, host2)
        assertTrue(r2.error ?: "", r2.success)
        assertEquals("https://flux.dev/docs?id=99", host2.editorBuffer)
    }

    @Test
    fun `enforces step limit on infinite loops and gates network permission`() {
        val host = SandboxScriptHost(allowNetwork = false)
        val loopRes = engine.execute("while (true) { let x = 1; }", host)
        assertFalse(loopRes.success)
        assertTrue(loopRes.error!!.contains("max execution steps"))

        val netRes = engine.execute("""httpGet("https://example.com");""", host)
        assertFalse(netRes.success)
        assertTrue(netRes.error!!.contains("disabled"))
    }
}
