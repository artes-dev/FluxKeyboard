package com.flux.foldakey.ime

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.flux.foldakey.FluxApplication
import com.flux.foldakey.model.DockMode
import com.flux.foldakey.model.FluxSetup
import com.flux.foldakey.model.KeyOverride
import com.flux.foldakey.model.PostureMode
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.model.TriggerAction
import com.flux.foldakey.prediction.Suggestion
import com.flux.foldakey.script.EditorBridge
import com.flux.foldakey.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class FluxInputMethodService : InputMethodService(), KeyboardCallbacks {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var app: FluxApplication
    private lateinit var rootContainer: FrameLayout
    private lateinit var foldedView: FoldedKeyboardView
    private lateinit var radialView: RadialThumbArcView

    private var currentSetup: FluxSetup = FluxSetup(id = "init", name = "Init")
    private var currentPosture: PostureMode = PostureMode.FOLDED
    private var sessionPostureOverride: PostureMode? = null
    private var currentFoldingFeature: FoldingFeature? = null
    private var windowTrackerJob: Job? = null

    private var currentLayer: KeyboardLayer = KeyboardLayer.ALPHA
    private var shifted: Boolean = false
    private var capsLocked: Boolean = false
    private var lastShiftTapMs: Long = 0L
    private var lastSpaceTapMs: Long = 0L

    private val composing = StringBuilder()
    private var lastCommittedWord: String? = null
    private var currentSuggestions: List<Suggestion> = emptyList()

    private data class AutoCorrectionRecord(val original: String, val corrected: String, val separator: String)
    private var lastAutoCorrection: AutoCorrectionRecord? = null

    private val editorBridge = object : EditorBridge {
        override fun commitText(text: String) {
            runOnMain {
                flushComposing()
                currentInputConnection?.commitText(text, 1)
            }
        }

        override fun replaceSelection(text: String) {
            runOnMain {
                flushComposing()
                currentInputConnection?.commitText(text, 1)
            }
        }

        override fun getSelectedText(): String {
            return currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
        }

        override fun deleteSurroundingText(before: Int, after: Int) {
            runOnMain {
                flushComposing()
                currentInputConnection?.deleteSurroundingText(before, after)
            }
        }

        override fun moveCursor(delta: Int) {
            runOnMain {
                flushComposing()
                val ic = currentInputConnection ?: return@runOnMain
                val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
                repeat(kotlin.math.abs(delta).coerceAtMost(200)) {
                    sendDownUpKeyEvents(keyCode)
                }
                ic.finishComposingText()
            }
        }

        override fun sendKeyEvent(keyCode: Int, ctrl: Boolean, alt: Boolean, shift: Boolean, meta: Boolean) {
            runOnMain {
                flushComposing()
                val ic = currentInputConnection ?: return@runOnMain
                var metaState = 0
                if (ctrl) metaState = metaState or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
                if (alt) metaState = metaState or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
                if (shift) metaState = metaState or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
                if (meta) metaState = metaState or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON

                val now = SystemClock.uptimeMillis()
                ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState))
                ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, metaState))
            }
        }

        override fun handleSpecialAction(action: SpecialKeyAction) {
            runOnMain { onSpecialAction(action) }
        }

        override fun getClipboardText(): String = app.clipboardStore.getCurrentSystemClipboardText()

        override fun setClipboardText(text: String) {
            runOnMain { app.clipboardStore.setSystemClipboard(text) }
        }

        override fun showFeedbackToast(message: String) {
            runOnMain {
                Toast.makeText(this@FluxInputMethodService, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = application as FluxApplication
        currentSetup = app.repository.activeSetup.value

        serviceScope.launch {
            app.repository.activeSetup.collectLatest { setup ->
                currentSetup = setup
                recomputePostureAndRender()
            }
        }

        serviceScope.launch {
            app.clipboardStore.items.collectLatest {
                renderActiveView()
            }
        }
    }

    override fun onCreateInputView(): View {
        rootContainer = FrameLayout(this)
        foldedView = FoldedKeyboardView(this, this)
        radialView = RadialThumbArcView(this, this)

        rootContainer.addView(
            foldedView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        rootContainer.addView(
            radialView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        attachWindowPostureTracker()
        recomputePostureAndRender()
        return rootContainer
    }

    private fun attachWindowPostureTracker() {
        windowTrackerJob?.cancel()
        val windowContext = window?.window?.context ?: return
        windowTrackerJob = serviceScope.launch {
            runCatching {
                WindowInfoTracker.getOrCreate(windowContext)
                    .windowLayoutInfo(windowContext)
                    .collectLatest { info ->
                        currentFoldingFeature = info.displayFeatures
                            .filterIsInstance<FoldingFeature>()
                            .firstOrNull()
                        recomputePostureAndRender()
                    }
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        composing.clear()
        lastAutoCorrection = null
        currentLayer = KeyboardLayer.ALPHA
        updateAutoCapitalization(info)
        refreshSuggestions()
        recomputePostureAndRender()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        recomputePostureAndRender()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        composing.clear()
        lastAutoCorrection = null
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        if (!::rootContainer.isInitialized) return

        val isFloatingUnfolded = currentPosture == PostureMode.UNFOLDED &&
            currentSetup.unfoldedConfig.touchPassThrough &&
            currentSetup.unfoldedConfig.dockMode == DockMode.FLOATING_EDGES

        if (isFloatingUnfolded) {
            val h = rootContainer.height
            outInsets.contentTopInsets = h
            outInsets.visibleTopInsets = h
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            radialView.computeTouchableRegion(outInsets.touchableRegion)
        } else {
            outInsets.contentTopInsets = 0
            outInsets.visibleTopInsets = 0
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
        }
    }

    override fun onTouchableRegionChanged() {
        if (::rootContainer.isInitialized) {
            rootContainer.requestLayout()
        }
    }

    private fun recomputePostureAndRender() {
        if (!::foldedView.isInitialized) return
        val nextPosture = PostureMonitor.resolvePosture(
            context = this,
            policy = currentSetup.posturePolicy,
            foldingFeature = currentFoldingFeature,
            sessionOverride = sessionPostureOverride,
        )
        currentPosture = nextPosture
        foldedView.visibility = if (nextPosture == PostureMode.FOLDED) View.VISIBLE else View.GONE
        radialView.visibility = if (nextPosture == PostureMode.UNFOLDED) View.VISIBLE else View.GONE
        renderActiveView()
        rootContainer.requestLayout()
    }

    private fun renderActiveView() {
        if (!::foldedView.isInitialized) return
        val clipItems = app.clipboardStore.items.value
        if (currentPosture == PostureMode.FOLDED) {
            foldedView.bind(
                setup = currentSetup,
                layer = currentLayer,
                shifted = shifted,
                capsLocked = capsLocked,
                suggestions = currentSuggestions,
                clipboardItems = clipItems,
            )
        } else {
            radialView.bind(
                setup = currentSetup,
                layer = currentLayer,
                shifted = shifted,
                capsLocked = capsLocked,
                suggestions = currentSuggestions,
                clipboardItems = clipItems,
            )
        }
    }

    // ---- KeyboardCallbacks ----

    override fun onKeyTap(spec: KeySpec, override: KeyOverride?) {
        performFeedback()
        val customTap = override?.customTapAction
        if (customTap != null) {
            app.actionExecutor.executeTrigger(customTap, currentSetup, editorBridge, serviceScope)
            return
        }

        if (spec.specialAction != SpecialKeyAction.NONE) {
            onSpecialAction(spec.specialAction)
            return
        }

        val text = override?.customLabel?.takeIf { spec.outputText.isNotEmpty() } ?: spec.outputText
        if (text.isEmpty()) return

        handleCharacterInput(text)
    }

    override fun onKeyLongPress(spec: KeySpec, override: KeyOverride?) {
        performFeedback(strong = true)
        val customLp = override?.customLongPressAction
        if (customLp != null) {
            app.actionExecutor.executeTrigger(customLp, currentSetup, editorBridge, serviceScope)
            return
        }

        if (spec.specialAction == SpecialKeyAction.BACKSPACE) {
            onBackspaceWord()
            return
        }
        if (spec.specialAction == SpecialKeyAction.SPACE || spec.specialAction == SpecialKeyAction.SWITCH_IME) {
            showInputMethodPicker()
            return
        }

        val lpText = override?.customSubLabel ?: spec.longPressText
        if (lpText.isNotEmpty()) {
            flushComposing()
            currentInputConnection?.commitText(lpText, 1)
            refreshSuggestions()
            renderActiveView()
        }
    }

    override fun onSpecialAction(action: SpecialKeyAction) {
        performFeedback()
        val ic = currentInputConnection
        when (action) {
            SpecialKeyAction.SHIFT -> {
                val now = System.currentTimeMillis()
                if (shifted && !capsLocked && (now - lastShiftTapMs) < 350L) {
                    capsLocked = true
                    shifted = true
                } else if (capsLocked) {
                    capsLocked = false
                    shifted = false
                } else {
                    shifted = !shifted
                }
                lastShiftTapMs = now
                renderActiveView()
            }

            SpecialKeyAction.BACKSPACE -> handleBackspace()

            SpecialKeyAction.SPACE -> handleSpaceKey()

            SpecialKeyAction.ENTER -> {
                commitCurrentComposing(applyAutocorrect = true)
                val imeOpts = currentInputEditorInfo?.imeOptions ?: 0
                val actionId = imeOpts and EditorInfo.IME_MASK_ACTION
                if (actionId != EditorInfo.IME_ACTION_NONE && (imeOpts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
                    ic?.performEditorAction(actionId)
                } else {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
                updateAutoCapitalization(currentInputEditorInfo)
                refreshSuggestions()
                renderActiveView()
            }

            SpecialKeyAction.LAYER_ALPHA -> {
                currentLayer = KeyboardLayer.ALPHA
                renderActiveView()
            }
            SpecialKeyAction.LAYER_SYMBOLS_1 -> {
                currentLayer = KeyboardLayer.SYMBOLS_1
                renderActiveView()
            }
            SpecialKeyAction.LAYER_SYMBOLS_2 -> {
                currentLayer = KeyboardLayer.SYMBOLS_2
                renderActiveView()
            }
            SpecialKeyAction.LAYER_EMOJI -> {
                currentLayer = if (currentLayer == KeyboardLayer.EMOJI) KeyboardLayer.ALPHA else KeyboardLayer.EMOJI
                renderActiveView()
            }
            SpecialKeyAction.LAYER_CLIPBOARD -> {
                app.clipboardStore.captureFromSystemClipboard()
                currentLayer = if (currentLayer == KeyboardLayer.CLIPBOARD) KeyboardLayer.ALPHA else KeyboardLayer.CLIPBOARD
                renderActiveView()
            }

            SpecialKeyAction.TOGGLE_POSTURE -> {
                sessionPostureOverride = if (currentPosture == PostureMode.FOLDED) {
                    PostureMode.UNFOLDED
                } else {
                    PostureMode.FOLDED
                }
                recomputePostureAndRender()
            }

            SpecialKeyAction.HIDE_KEYBOARD -> requestHideSelf(0)

            SpecialKeyAction.SWITCH_IME -> {
                val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    runCatching { switchToNextInputMethod(false) }.getOrDefault(false)
                } else {
                    false
                }
                if (!switched) {
                    showInputMethodPicker()
                }
            }

            SpecialKeyAction.CURSOR_LEFT -> editorBridge.moveCursor(-1)
            SpecialKeyAction.CURSOR_RIGHT -> editorBridge.moveCursor(1)

            SpecialKeyAction.SELECT_ALL -> {
                flushComposing()
                ic?.performContextMenuAction(android.R.id.selectAll)
            }
            SpecialKeyAction.COPY -> {
                flushComposing()
                ic?.performContextMenuAction(android.R.id.copy)
                mainHandler.postDelayed({ app.clipboardStore.captureFromSystemClipboard() }, 120L)
            }
            SpecialKeyAction.CUT -> {
                flushComposing()
                ic?.performContextMenuAction(android.R.id.cut)
                mainHandler.postDelayed({ app.clipboardStore.captureFromSystemClipboard() }, 120L)
            }
            SpecialKeyAction.PASTE -> {
                flushComposing()
                ic?.performContextMenuAction(android.R.id.paste)
            }
            SpecialKeyAction.UNDO -> {
                flushComposing()
                if (ic?.performContextMenuAction(android.R.id.undo) != true) {
                    editorBridge.sendKeyEvent(KeyEvent.KEYCODE_Z, ctrl = true)
                }
            }
            SpecialKeyAction.REDO -> {
                flushComposing()
                if (ic?.performContextMenuAction(android.R.id.redo) != true) {
                    editorBridge.sendKeyEvent(KeyEvent.KEYCODE_Y, ctrl = true)
                }
            }
            SpecialKeyAction.OPEN_STUDIO -> {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }
            SpecialKeyAction.NONE -> Unit
        }
    }

    override fun onSuggestionSelected(suggestion: Suggestion) {
        performFeedback()
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            ic.commitText("${suggestion.word} ", 1)
            composing.clear()
        } else {
            ic.commitText("${suggestion.word} ", 1)
        }
        learnWord(suggestion.word)
        lastAutoCorrection = null
        updateAutoCapitalization(currentInputEditorInfo)
        refreshSuggestions()
        renderActiveView()
    }

    override fun onCommitRawText(text: String) {
        performFeedback()
        flushComposing()
        currentInputConnection?.commitText(text, 1)
        if (currentLayer == KeyboardLayer.CLIPBOARD) {
            currentLayer = KeyboardLayer.ALPHA
        }
        refreshSuggestions()
        renderActiveView()
    }

    override fun onCursorScrub(deltaChars: Int) {
        performFeedback()
        editorBridge.moveCursor(deltaChars)
    }

    override fun onBackspaceWord() {
        performFeedback(strong = true)
        val ic = currentInputConnection ?: return
        if (composing.isNotEmpty()) {
            composing.clear()
            ic.setComposingText("", 1)
            refreshSuggestions()
            renderActiveView()
            return
        }
        val before = ic.getTextBeforeCursor(48, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        var i = before.length - 1
        while (i > 0 && before[i].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val deleteCount = (before.length - i).coerceAtLeast(1)
        ic.deleteSurroundingText(deleteCount, 0)
    }

    override fun onThumbGestureResolved(event: ResolvedGestureEvent) {
        performFeedback(strong = true)
        app.actionExecutor.executeTrigger(
            action = event.binding.action,
            setup = currentSetup,
            bridge = editorBridge,
            scope = serviceScope,
        )
    }

    override fun onVerticalAnchorChanged(newRatio: Float) {
        app.repository.updateActiveSetup { setup ->
            setup.copy(
                unfoldedConfig = setup.unfoldedConfig.copy(verticalAnchorRatio = newRatio),
            )
        }
    }

    // ---- Typing & Prediction Helpers ----

    private fun handleCharacterInput(text: String) {
        val ic = currentInputConnection ?: return
        lastAutoCorrection = null

        val isWordChar = text.length == 1 && (text[0].isLetter() || text[0] == '\'')
        val usePredictive = currentSetup.typingConfig.predictiveEnabled && isPredictionAllowedForField()

        if (usePredictive && isWordChar) {
            composing.append(text)
            ic.setComposingText(composing.toString(), 1)
            if (shifted && !capsLocked) {
                shifted = false
            }
            refreshSuggestions()
            renderActiveView()
        } else {
            val isPunctuation = text.length == 1 && text[0] in setOf('.', ',', '!', '?', ';', ':')
            if (isPunctuation && composing.isNotEmpty()) {
                val applied = commitCurrentComposing(applyAutocorrect = true, separator = text)
                ic.commitText(text, 1)
                if (applied == null) {
                    lastAutoCorrection = null
                }
            } else {
                flushComposing()
                ic.commitText(text, 1)
            }
            if (shifted && !capsLocked) shifted = false
            updateAutoCapitalization(currentInputEditorInfo)
            refreshSuggestions()
            renderActiveView()
        }
    }

    private fun handleSpaceKey() {
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()

        // Double-space inserts ". "
        if (currentSetup.typingConfig.doubleSpacePeriod &&
            composing.isEmpty() &&
            (now - lastSpaceTapMs) < 380L
        ) {
            val before = ic.getTextBeforeCursor(3, 0)?.toString().orEmpty()
            if (before.endsWith(" ") && before.length >= 2 && before[before.length - 2].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                lastSpaceTapMs = 0L
                updateAutoCapitalization(currentInputEditorInfo)
                refreshSuggestions()
                renderActiveView()
                return
            }
        }
        lastSpaceTapMs = now

        if (composing.isNotEmpty()) {
            commitCurrentComposing(applyAutocorrect = true, separator = " ")
        }
        ic.commitText(" ", 1)
        updateAutoCapitalization(currentInputEditorInfo)
        refreshSuggestions()
        renderActiveView()
    }

    private fun handleBackspace() {
        val ic = currentInputConnection ?: return

        // Smart undo of last autocorrection when immediately pressing backspace
        val undoRecord = lastAutoCorrection
        if (undoRecord != null && composing.isEmpty()) {
            val expectedSuffix = undoRecord.corrected + undoRecord.separator
            val before = ic.getTextBeforeCursor(expectedSuffix.length, 0)?.toString().orEmpty()
            if (before == expectedSuffix) {
                ic.deleteSurroundingText(expectedSuffix.length, 0)
                composing.clear()
                composing.append(undoRecord.original)
                ic.setComposingText(composing.toString(), 1)
                lastAutoCorrection = null
                refreshSuggestions()
                renderActiveView()
                return
            }
            lastAutoCorrection = null
        }

        if (composing.isNotEmpty()) {
            composing.deleteCharAt(composing.length - 1)
            ic.setComposingText(composing.toString(), 1)
            refreshSuggestions()
            renderActiveView()
            return
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        updateAutoCapitalization(currentInputEditorInfo)
        refreshSuggestions()
        renderActiveView()
    }

    private fun commitCurrentComposing(
        applyAutocorrect: Boolean,
        separator: String = "",
    ): AutoCorrectionRecord? {
        val ic = currentInputConnection ?: return null
        if (composing.isEmpty()) return null

        val raw = composing.toString()
        val top = currentSuggestions.firstOrNull()
        val shouldCorrect = applyAutocorrect &&
            currentSetup.typingConfig.autocorrectEnabled &&
            top != null &&
            top.isAutoCommit &&
            !top.word.equals(raw, ignoreCase = false)

        val finalWord = if (shouldCorrect) top.word else raw
        ic.commitText(finalWord, 1)
        composing.clear()
        learnWord(finalWord)

        val record = if (shouldCorrect) AutoCorrectionRecord(raw, finalWord, separator) else null
        lastAutoCorrection = record
        return record
    }

    private fun flushComposing() {
        if (composing.isNotEmpty()) {
            val raw = composing.toString()
            currentInputConnection?.finishComposingText()
            composing.clear()
            learnWord(raw)
        }
    }

    private fun learnWord(word: String) {
        val clean = word.trim()
        if (clean.length < 2) return
        app.predictiveEngine.learnCommittedWord(clean, lastCommittedWord)
        app.repository.recordUserWord(clean, weightDelta = 5)
        lastCommittedWord = clean
    }

    private fun refreshSuggestions() {
        if (!currentSetup.typingConfig.predictiveEnabled || !isPredictionAllowedForField()) {
            currentSuggestions = emptyList()
            return
        }
        currentSuggestions = app.predictiveEngine.suggest(
            composing = composing.toString(),
            previousWord = lastCommittedWord,
            autocorrectEnabled = currentSetup.typingConfig.autocorrectEnabled,
            aggressiveness = currentSetup.typingConfig.autocorrectAggressiveness,
            limit = 3,
        )
    }

    private fun isPredictionAllowedForField(): Boolean {
        val info = currentInputEditorInfo ?: return true
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val isPassword = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        val isNoSuggest = (info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        return !isPassword && !isNoSuggest
    }

    private fun updateAutoCapitalization(info: EditorInfo?) {
        if (!currentSetup.typingConfig.autoCapitalize || capsLocked) return
        val ic = currentInputConnection ?: return
        val inputType = info?.inputType ?: return
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) {
            shifted = false
            return
        }
        val capsMode = ic.getCursorCapsMode(inputType)
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        val atStart = extracted?.text?.isEmpty() == true
        shifted = capsMode != 0 || atStart
    }

    private fun performFeedback(strong: Boolean = false) {
        val cfg = currentSetup.typingConfig
        if (cfg.hapticEnabled) {
            val ms = (if (strong) cfg.hapticDurationMs * 2 else cfg.hapticDurationMs).coerceIn(5, 50).toLong()
            runCatching {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
        if (cfg.soundEnabled) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.4f)
        }
    }

    private fun showInputMethodPicker() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
