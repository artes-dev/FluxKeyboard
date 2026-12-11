package com.flux.foldakey.script

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.IntentDefinition
import com.flux.foldakey.model.IntentKind
import com.flux.foldakey.model.MacroDefinition
import com.flux.foldakey.model.MacroStep
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.TriggerAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

interface EditorBridge {
    fun commitText(text: String)
    fun replaceSelection(text: String)
    fun getSelectedText(): String
    fun deleteSurroundingText(before: Int, after: Int)
    fun moveCursor(delta: Int)
    fun sendKeyEvent(keyCode: Int, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false, meta: Boolean = false)
    fun handleSpecialAction(action: SpecialKeyAction)
    fun getClipboardText(): String
    fun setClipboardText(text: String)
    fun showFeedbackToast(message: String)
}

class ActionExecutor(
    private val context: Context,
    private val scriptEngine: FluxScriptEngine = FluxScriptEngine(),
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    fun executeTrigger(
        action: TriggerAction,
        setup: FluxSetup,
        bridge: EditorBridge,
        scope: CoroutineScope,
    ) {
        when (action) {
            is TriggerAction.KeyTrigger -> executeKeyTrigger(action, bridge)
            is TriggerAction.MacroTrigger -> {
                val macro = setup.macros.firstOrNull { it.id == action.macroId } ?: return
                scope.launch(Dispatchers.Default) {
                    executeMacro(macro, bridge)
                }
            }
            is TriggerAction.ScriptTrigger -> {
                val script = setup.scripts.firstOrNull { it.id == action.scriptId } ?: return
                scope.launch(Dispatchers.IO) {
                    val host = createImeScriptHost(setup, bridge)
                    val result = scriptEngine.execute(script.code, host)
                    if (!result.success) {
                        bridge.showFeedbackToast("Script error: ${result.error}")
                    }
                }
            }
            is TriggerAction.IntentTrigger -> {
                val intentDef = setup.intents.firstOrNull { it.id == action.intentId } ?: return
                if (!setup.gestures.allowIntentsInScripts) {
                    bridge.showFeedbackToast("Android Intents are disabled in settings")
                    return
                }
                dispatchIntentDefinition(intentDef, bridge)
            }
        }
    }

    private fun executeKeyTrigger(trigger: TriggerAction.KeyTrigger, bridge: EditorBridge) {
        if (trigger.specialAction != SpecialKeyAction.NONE) {
            bridge.handleSpecialAction(trigger.specialAction)
            return
        }
        if (trigger.keyCode != 0) {
            bridge.sendKeyEvent(
                keyCode = trigger.keyCode,
                ctrl = trigger.ctrl,
                alt = trigger.alt,
                shift = trigger.shift,
                meta = trigger.meta,
            )
            return
        }
        if (trigger.text.isNotEmpty()) {
            bridge.commitText(trigger.text)
        }
    }

    fun executeMacro(macro: MacroDefinition, bridge: EditorBridge) {
        for (step in macro.steps) {
            when (step) {
                is MacroStep.InsertText -> bridge.commitText(step.text)
                is MacroStep.SendKey -> bridge.sendKeyEvent(
                    keyCode = step.keyCode,
                    ctrl = step.ctrl,
                    alt = step.alt,
                    shift = step.shift,
                    meta = step.meta,
                )
                is MacroStep.MoveCursor -> bridge.moveCursor(step.delta)
                is MacroStep.DeleteChars -> bridge.deleteSurroundingText(step.before, step.after)
                is MacroStep.EditorCommand -> bridge.handleSpecialAction(step.command)
                is MacroStep.SwitchLayer -> bridge.handleSpecialAction(step.layer)
                is MacroStep.DelayMs -> Thread.sleep(step.ms.coerceIn(0, 1500))
            }
        }
    }

    fun dispatchIntentDefinition(def: IntentDefinition, bridge: EditorBridge): Boolean {
        val selection = bridge.getSelectedText()
        val clipboard = bridge.getClipboardText()
        val uriExpanded = interpolateTemplate(def.uriTemplate, selection, clipboard, urlEncode = true)

        return try {
            when (def.kind) {
                IntentKind.LAUNCH_APP -> launchAppByPackage(def.packageName)
                IntentKind.VIEW_URI -> openUrl(uriExpanded)
                IntentKind.CUSTOM_INTENT -> {
                    val intent = Intent(def.action.ifBlank { Intent.ACTION_VIEW }).apply {
                        if (uriExpanded.isNotBlank()) data = Uri.parse(uriExpanded)
                        if (def.packageName.isNotBlank()) setPackage(def.packageName)
                        for ((k, v) in def.extras) {
                            putExtra(k, interpolateTemplate(v, selection, clipboard, urlEncode = false))
                        }
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true
                }
                IntentKind.BROADCAST -> {
                    val intent = Intent(def.action).apply {
                        if (def.packageName.isNotBlank()) setPackage(def.packageName)
                        if (uriExpanded.isNotBlank()) data = Uri.parse(uriExpanded)
                        for ((k, v) in def.extras) {
                            putExtra(k, interpolateTemplate(v, selection, clipboard, urlEncode = false))
                        }
                    }
                    context.sendBroadcast(intent)
                    true
                }
            }
        } catch (e: Exception) {
            bridge.showFeedbackToast("Intent failed: ${e.message}")
            false
        }
    }

    private fun launchAppByPackage(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return true
    }

    private fun openUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }

    private fun createImeScriptHost(setup: FluxSetup, bridge: EditorBridge): ScriptHost =
        object : ScriptHost {
            override val allowNetwork: Boolean = setup.gestures.allowNetworkInScripts
            override val allowIntents: Boolean = setup.gestures.allowIntentsInScripts

            override fun insert(text: String) = bridge.commitText(text)
            override fun replaceSelection(text: String) = bridge.replaceSelection(text)
            override fun getSelection(): String = bridge.getSelectedText()
            override fun deleteBefore(count: Int) = bridge.deleteSurroundingText(count, 0)
            override fun deleteAfter(count: Int) = bridge.deleteSurroundingText(0, count)
            override fun moveCursor(delta: Int) = bridge.moveCursor(delta)
            override fun selectAll() = bridge.handleSpecialAction(SpecialKeyAction.SELECT_ALL)

            override fun sendKey(keyName: String, mods: Set<String>) {
                val code = resolveKeyCode(keyName)
                if (code != KeyEvent.KEYCODE_UNKNOWN) {
                    bridge.sendKeyEvent(
                        keyCode = code,
                        ctrl = "ctrl" in mods || "control" in mods,
                        alt = "alt" in mods,
                        shift = "shift" in mods,
                        meta = "meta" in mods || "cmd" in mods,
                    )
                }
            }

            override fun switchLayer(layerName: String) {
                val action = when (layerName.lowercase(Locale.US)) {
                    "alpha", "abc" -> SpecialKeyAction.LAYER_ALPHA
                    "symbols", "sym", "123" -> SpecialKeyAction.LAYER_SYMBOLS_1
                    "symbols2", "sym2" -> SpecialKeyAction.LAYER_SYMBOLS_2
                    "emoji" -> SpecialKeyAction.LAYER_EMOJI
                    "clipboard", "clip" -> SpecialKeyAction.LAYER_CLIPBOARD
                    else -> SpecialKeyAction.LAYER_ALPHA
                }
                bridge.handleSpecialAction(action)
            }

            override fun getClipboard(): String = bridge.getClipboardText()
            override fun setClipboard(text: String) = bridge.setClipboardText(text)
            override fun toast(message: String) = bridge.showFeedbackToast(message)
            override fun sleep(ms: Long) = Thread.sleep(ms.coerceIn(0, 1500))

            override fun httpGet(url: String, headers: Map<String, String>): String {
                val reqBuilder = Request.Builder().url(url).get()
                headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    return resp.body?.string().orEmpty()
                }
            }

            override fun httpPost(url: String, body: String, headers: Map<String, String>): String {
                val contentType = headers["Content-Type"] ?: "application/json; charset=utf-8"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(body.toRequestBody(contentType.toMediaType()))
                headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    return resp.body?.string().orEmpty()
                }
            }

            override fun launchApp(packageName: String): Boolean = launchAppByPackage(packageName)
            override fun openUrl(url: String): Boolean = openUrl(url)

            override fun sendIntent(action: String, uri: String?, extras: Map<String, String>): Boolean {
                return try {
                    val intent = Intent(action).apply {
                        if (!uri.isNullOrBlank()) data = Uri.parse(uri)
                        extras.forEach { (k, v) -> putExtra(k, v) }
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }

    companion object {
        fun interpolateTemplate(
            template: String,
            selection: String,
            clipboard: String,
            urlEncode: Boolean,
        ): String {
            fun enc(v: String) = if (urlEncode) URLEncoder.encode(v, "UTF-8") else v
            val selOrClip = selection.ifBlank { clipboard }
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            return template
                .replace("{{selection_or_clipboard}}", enc(selOrClip))
                .replace("{{selection}}", enc(selection))
                .replace("{{clipboard}}", enc(clipboard))
                .replace("{{date}}", enc(date))
                .replace("{{uuid}}", UUID.randomUUID().toString())
        }

        fun resolveKeyCode(name: String): Int {
            val clean = name.trim().uppercase(Locale.US)
            return when (clean) {
                "ENTER", "RETURN" -> KeyEvent.KEYCODE_ENTER
                "BACKSPACE", "DEL" -> KeyEvent.KEYCODE_DEL
                "TAB" -> KeyEvent.KEYCODE_TAB
                "ESC", "ESCAPE" -> KeyEvent.KEYCODE_ESCAPE
                "SPACE" -> KeyEvent.KEYCODE_SPACE
                "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT
                "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
                "UP" -> KeyEvent.KEYCODE_DPAD_UP
                "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
                "HOME" -> KeyEvent.KEYCODE_MOVE_HOME
                "END" -> KeyEvent.KEYCODE_MOVE_END
                "C" -> KeyEvent.KEYCODE_C
                "V" -> KeyEvent.KEYCODE_V
                "X" -> KeyEvent.KEYCODE_X
                "Z" -> KeyEvent.KEYCODE_Z
                "Y" -> KeyEvent.KEYCODE_Y
                "A" -> KeyEvent.KEYCODE_A
                else -> KeyEvent.keyCodeFromString("KEYCODE_$clean")
            }
        }
    }
}

/**
 * In-memory sandbox ScriptHost for testing scripts live inside Flux Studio.
 */
class SandboxScriptHost(
    initialText: String = "hello foldable world",
    initialSelection: String = "foldable",
    initialClipboard: String = "https://example.com/?utm_source=test&id=42",
    override val allowNetwork: Boolean = false,
    override val allowIntents: Boolean = true,
) : ScriptHost {
    var editorBuffer: String = initialText
    var selectedText: String = initialSelection
    var clipboardText: String = initialClipboard
    val events = mutableListOf<String>()

    override fun insert(text: String) {
        editorBuffer += text
        events.add("insert(\"$text\")")
    }

    override fun replaceSelection(text: String) {
        editorBuffer = if (selectedText.isNotEmpty() && editorBuffer.contains(selectedText)) {
            editorBuffer.replaceFirst(selectedText, text)
        } else {
            editorBuffer + text
        }
        selectedText = text
        events.add("replaceSelection(\"$text\")")
    }

    override fun getSelection(): String = selectedText

    override fun deleteBefore(count: Int) {
        editorBuffer = editorBuffer.dropLast(count.coerceAtLeast(0))
        events.add("deleteBefore($count)")
    }

    override fun deleteAfter(count: Int) {
        events.add("deleteAfter($count)")
    }

    override fun moveCursor(delta: Int) {
        events.add("moveCursor($delta)")
    }

    override fun selectAll() {
        selectedText = editorBuffer
        events.add("selectAll()")
    }

    override fun sendKey(keyName: String, mods: Set<String>) {
        events.add("key(${mods.joinToString("+")}${if (mods.isNotEmpty()) "+" else ""}$keyName)")
    }

    override fun switchLayer(layerName: String) {
        events.add("switchLayer($layerName)")
    }

    override fun getClipboard(): String = clipboardText

    override fun setClipboard(text: String) {
        clipboardText = text
        events.add("setClipboard(\"$text\")")
    }

    override fun toast(message: String) {
        events.add("toast(\"$message\")")
    }

    override fun sleep(ms: Long) {
        events.add("sleep(${ms}ms)")
    }

    override fun httpGet(url: String, headers: Map<String, String>): String {
        events.add("httpGet($url)")
        return "{\"sandbox\":true}"
    }

    override fun httpPost(url: String, body: String, headers: Map<String, String>): String {
        events.add("httpPost($url, ${body.length} chars)")
        return "{\"sandbox\":true}"
    }

    override fun launchApp(packageName: String): Boolean {
        events.add("launchApp($packageName)")
        return true
    }

    override fun openUrl(url: String): Boolean {
        events.add("openUrl($url)")
        return true
    }

    override fun sendIntent(action: String, uri: String?, extras: Map<String, String>): Boolean {
        events.add("sendIntent($action, uri=$uri, extras=$extras)")
        return true
    }
}
