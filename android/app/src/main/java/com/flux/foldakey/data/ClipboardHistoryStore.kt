package com.flux.foldakey.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class ClipboardEntry(
    val id: String = UUID.randomUUID().toString().take(10),
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
)

class ClipboardHistoryStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(File(context.filesDir, "flux_store").apply { mkdirs() }, "clipboard.json")

    private val _items = MutableStateFlow<List<ClipboardEntry>>(emptyList())
    val items: StateFlow<List<ClipboardEntry>> = _items.asStateFlow()

    private val systemClipboard: ClipboardManager?
        get() = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    init {
        load()
        systemClipboard?.addPrimaryClipChangedListener {
            captureFromSystemClipboard()
        }
    }

    private fun load() {
        runCatching {
            if (file.exists()) {
                _items.value = json.decodeFromString<List<ClipboardEntry>>(file.readText())
            }
        }
    }

    private fun save() {
        runCatching {
            file.writeText(json.encodeToString(_items.value))
        }
    }

    fun captureFromSystemClipboard(): String {
        val clip = systemClipboard?.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
        if (text.isNotEmpty()) {
            addItem(text)
        }
        return text
    }

    fun getCurrentSystemClipboardText(): String {
        val clip = systemClipboard?.primaryClip ?: return _items.value.firstOrNull()?.text.orEmpty()
        if (clip.itemCount == 0) return _items.value.firstOrNull()?.text.orEmpty()
        return clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
    }

    fun setSystemClipboard(text: String) {
        systemClipboard?.setPrimaryClip(ClipData.newPlainText("Flux Keyboard", text))
        addItem(text)
    }

    @Synchronized
    fun addItem(text: String) {
        if (text.isBlank()) return
        val existingPinned = _items.value.firstOrNull { it.text == text }?.pinned ?: false
        val filtered = _items.value.filterNot { it.text == text }
        val updated = listOf(ClipboardEntry(text = text, pinned = existingPinned)) + filtered
        val pinned = updated.filter { it.pinned }
        val unpinned = updated.filterNot { it.pinned }.take(25)
        _items.value = pinned + unpinned
        save()
    }

    @Synchronized
    fun togglePin(id: String) {
        _items.value = _items.value
            .map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
            .sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.timestamp })
        save()
    }

    @Synchronized
    fun deleteItem(id: String) {
        _items.value = _items.value.filterNot { it.id == id }
        save()
    }

    @Synchronized
    fun clearUnpinned() {
        _items.value = _items.value.filter { it.pinned }
        save()
    }
}
