package com.flux.foldakey

import com.flux.foldakey.prediction.PredictiveTypingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PredictiveTypingEngineTest {

    private lateinit var engine: PredictiveTypingEngine

    @Before
    fun setup() {
        engine = PredictiveTypingEngine()
        engine.loadWordList(
            mapOf(
                "the" to 9999,
                "there" to 9100,
                "their" to 9080,
                "hello" to 9150,
                "help" to 7730,
                "keyboard" to 5850,
                "foldable" to 5830,
                "friend" to 6640,
                "receive" to 4310,
                "tomorrow" to 8690,
                "you" to 9540,
                "thank" to 9070,
            ),
        )
    }

    @Test
    fun `completes prefixes ordered by frequency`() {
        val suggestions = engine.suggest("hel")
        assertTrue(suggestions.isNotEmpty())
        assertEquals("hello", suggestions.first().word)
        assertTrue(suggestions.any { it.word == "help" })
    }

    @Test
    fun `autocorrects common transpositions and adjacent typos preserving case`() {
        val teh = engine.suggest("Teh")
        assertEquals("The", teh.first().word)
        assertTrue(teh.first().isAutoCommit)

        val kb = engine.suggest("keybaord")
        assertEquals("keyboard", kb.first().word)
        assertTrue(kb.first().isAutoCommit)

        val dup = engine.suggest("helllo")
        assertEquals("hello", dup.first().word)
        assertTrue(dup.first().isAutoCommit)
    }

    @Test
    fun `does not auto-override exact known dictionary words`() {
        val res = engine.suggest("help")
        assertEquals("help", res.first().word)
        assertFalse(res.first().isAutoCommit)
    }

    @Test
    fun `predicts next words via bigrams and learns custom words`() {
        val next = engine.predictNextWords("thank")
        assertEquals("you", next.first().word)

        engine.learnCommittedWord("fluxkey", previousWord = "custom")
        assertTrue(engine.isKnownWord("fluxkey"))
        val learnedNext = engine.predictNextWords("custom")
        assertEquals("fluxkey", learnedNext.first().word)
    }
}
