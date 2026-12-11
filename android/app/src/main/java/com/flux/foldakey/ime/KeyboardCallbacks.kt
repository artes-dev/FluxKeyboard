package com.flux.foldakey.ime

import com.flux.foldakey.model.KeyOverride
import com.flux.foldakey.model.SpecialKeyAction
import com.flux.foldakey.prediction.Suggestion

interface KeyboardCallbacks {
    fun onKeyTap(spec: KeySpec, override: KeyOverride?)
    fun onKeyLongPress(spec: KeySpec, override: KeyOverride?)
    fun onSpecialAction(action: SpecialKeyAction)
    fun onSuggestionSelected(suggestion: Suggestion)
    fun onCommitRawText(text: String)
    fun onCursorScrub(deltaChars: Int)
    fun onBackspaceWord()
    fun onThumbGestureResolved(event: ResolvedGestureEvent)
    fun onVerticalAnchorChanged(newRatio: Float)
    fun onTouchableRegionChanged()
}
