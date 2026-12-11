package com.flux.foldakey.prediction

import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

data class Suggestion(
    val word: String,
    val score: Double,
    val isAutoCommit: Boolean = false,
    val isNextWord: Boolean = false,
)

class PredictiveTypingEngine {

    private class TrieNode {
        val children = HashMap<Char, TrieNode>()
        var frequency: Int = 0
        var word: String? = null
    }

    private val root = TrieNode()
    private val vocabulary = HashMap<String, Int>(4096)
    private val personalWords = HashMap<String, Int>()
    private val bigrams = HashMap<String, MutableMap<String, Int>>()

    init {
        loadDefaultBigrams()
    }

    @Synchronized
    fun loadDictionaryLines(lines: Sequence<String>) {
        var rank = 0
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split('\t', ' ', ',')
            val word = parts[0].trim().lowercase(Locale.US)
            if (word.isEmpty()) continue
            val freq = parts.getOrNull(1)?.trim()?.toIntOrNull()
                ?: maxOf(10, 10_000 - rank * 3)
            insertWordInternal(word, freq)
            rank++
        }
    }

    @Synchronized
    fun loadWordList(words: Map<String, Int>) {
        for ((w, freq) in words) {
            insertWordInternal(w.lowercase(Locale.US), freq)
        }
    }

    @Synchronized
    fun syncPersonalDictionary(words: Map<String, Int>) {
        personalWords.clear()
        for ((w, freq) in words) {
            val lower = w.lowercase(Locale.US)
            personalWords[lower] = freq
            insertWordInternal(lower, maxOf(vocabulary[lower] ?: 0, freq + 2000))
        }
    }

    @Synchronized
    fun learnCommittedWord(word: String, previousWord: String?) {
        val clean = word.trim().lowercase(Locale.US)
        if (clean.length >= 2 && clean.all { it.isLetter() || it == '\'' }) {
            val nextFreq = (vocabulary[clean] ?: 300) + 40
            insertWordInternal(clean, nextFreq)
            personalWords[clean] = (personalWords[clean] ?: 100) + 10
        }
        val prev = previousWord?.trim()?.lowercase(Locale.US)
        if (!prev.isNullOrEmpty() && clean.isNotEmpty()) {
            val followers = bigrams.getOrPut(prev) { HashMap() }
            followers[clean] = (followers[clean] ?: 0) + 15
        }
    }

    private fun insertWordInternal(word: String, freq: Int) {
        val existing = vocabulary[word] ?: 0
        val best = maxOf(existing, freq)
        vocabulary[word] = best

        var node = root
        for (ch in word) {
            node = node.children.getOrPut(ch) { TrieNode() }
        }
        node.frequency = best
        node.word = word
    }

    @Synchronized
    fun isKnownWord(word: String): Boolean {
        val lower = word.lowercase(Locale.US)
        return vocabulary.containsKey(lower) || personalWords.containsKey(lower)
    }

    @Synchronized
    fun predictNextWords(previousWord: String?, limit: Int = 3): List<Suggestion> {
        val prev = previousWord?.trim()?.lowercase(Locale.US)
        val followers = if (!prev.isNullOrEmpty()) bigrams[prev] else null
        if (!followers.isNullOrEmpty()) {
            return followers.entries
                .sortedByDescending { it.value }
                .take(limit)
                .map { Suggestion(word = it.key, score = it.value.toDouble(), isNextWord = true) }
        }
        return listOf("the", "I", "to").take(limit).mapIndexed { idx, w ->
            Suggestion(word = w, score = (100 - idx * 10).toDouble(), isNextWord = true)
        }
    }

    @Synchronized
    fun suggest(
        composing: String,
        previousWord: String? = null,
        autocorrectEnabled: Boolean = true,
        aggressiveness: Float = 0.65f,
        limit: Int = 3,
    ): List<Suggestion> {
        val raw = composing.trim()
        if (raw.isEmpty()) {
            return predictNextWords(previousWord, limit)
        }

        val lower = raw.lowercase(Locale.US)
        val caseStyle = detectCaseStyle(raw)
        val exactKnown = isKnownWord(lower)

        val candidates = LinkedHashMap<String, Double>()

        // 1. Exact match boost
        if (exactKnown) {
            val baseFreq = (vocabulary[lower] ?: 500).toDouble()
            candidates[lower] = baseFreq * 1.45 + 5000.0
        }

        // 2. Prefix completions via Trie
        val prefixNode = findNode(lower)
        if (prefixNode != null) {
            val collected = ArrayList<Pair<String, Int>>(32)
            collectSubtree(prefixNode, collected, maxNodes = 90)
            for ((word, freq) in collected) {
                val lenPenalty = 1.0 + (word.length - lower.length) * 0.08
                val score = (freq.toDouble() / lenPenalty) + if (word == lower) 6000.0 else 3200.0
                candidates[word] = maxOf(candidates[word] ?: 0.0, score)
            }
        }

        // 3. Fuzzy keyboard-proximity Damerau-Levenshtein autocorrect
        if (autocorrectEnabled && lower.length >= 2) {
            val maxDist = when {
                lower.length <= 3 -> 1.15
                aggressiveness >= 0.75f -> 2.15
                aggressiveness >= 0.40f -> 1.75
                else -> 1.25
            }
            val prevFollowers = previousWord?.lowercase(Locale.US)?.let { bigrams[it] }

            for ((dictWord, freq) in vocabulary) {
                if (abs(dictWord.length - lower.length) > 2) continue
                // Quick char-overlap pruning for fast IME latency (<3ms)
                if (lower.length >= 4 && !sharesAnchorChar(lower, dictWord)) continue

                val dist = weightedDamerauLevenshtein(lower, dictWord, maxDist)
                if (dist <= maxDist) {
                    val distanceFactor = when {
                        dist == 0.0 -> 3.0
                        dist <= 0.6 -> 1.65
                        dist <= 1.05 -> 1.05
                        dist <= 1.55 -> 0.52
                        else -> 0.24
                    }
                    val bigramBoost = (prevFollowers?.get(dictWord) ?: 0) * 18.0
                    val score = freq * distanceFactor + bigramBoost + (1.0 / (dist + 0.15)) * 600.0
                    candidates[dictWord] = maxOf(candidates[dictWord] ?: 0.0, score)
                }
            }
        }

        // Apply bigram boosts to all candidates
        val prevFollowers = previousWord?.lowercase(Locale.US)?.let { bigrams[it] }
        if (prevFollowers != null) {
            for ((w, bonus) in prevFollowers) {
                if (candidates.containsKey(w)) {
                    candidates[w] = candidates[w]!! + bonus * 25.0
                }
            }
        }

        val ranked = candidates.entries
            .sortedByDescending { it.value }
            .take(limit)
            .mapIndexed { idx, (word, score) ->
                val formatted = applyCaseStyle(word, caseStyle)
                val shouldAutoCommit = idx == 0 &&
                    autocorrectEnabled &&
                    !exactKnown &&
                    word != lower &&
                    lower.length >= 2 &&
                    aggressiveness > 0.1f &&
                    weightedDamerauLevenshtein(lower, word, 2.2) <= (1.05 + aggressiveness * 0.85)
                Suggestion(
                    word = formatted,
                    score = score,
                    isAutoCommit = shouldAutoCommit,
                )
            }

        // Always keep user's literal word visible if autocorrect overrides index 0
        if (ranked.isNotEmpty() && ranked.first().isAutoCommit && ranked.none { it.word.equals(raw, ignoreCase = true) }) {
            return if (ranked.size >= limit) {
                listOf(ranked[0], Suggestion(word = raw, score = 0.0, isAutoCommit = false)) +
                    ranked.drop(1).take(limit - 2)
            } else {
                ranked + Suggestion(word = raw, score = 0.0, isAutoCommit = false)
            }
        }

        return if (ranked.isEmpty()) {
            listOf(Suggestion(word = raw, score = 0.0))
        } else {
            ranked
        }
    }

    private fun findNode(prefix: String): TrieNode? {
        var curr = root
        for (ch in prefix) {
            curr = curr.children[ch] ?: return null
        }
        return curr
    }

    private fun collectSubtree(node: TrieNode, out: MutableList<Pair<String, Int>>, maxNodes: Int) {
        val stack = ArrayDeque<TrieNode>()
        stack.addLast(node)
        var visited = 0
        while (stack.isNotEmpty() && visited < maxNodes) {
            val current = stack.removeFirst()
            visited++
            val w = current.word
            if (w != null) {
                out.add(w to current.frequency)
            }
            for (child in current.children.values) {
                stack.addLast(child)
            }
        }
    }

    private fun sharesAnchorChar(a: String, b: String): Boolean {
        val a0 = a[0]
        val b0 = b[0]
        if (a0 == b0 || keyDistance(a0, b0) <= 1.25) return true
        if (a.length > 1 && b.length > 1 && (a[0] == b[1] && a[1] == b[0])) return true
        return false
    }

    /**
     * Weighted Damerau-Levenshtein distance with QWERTY spatial key-proximity cost.
     */
    fun weightedDamerauLevenshtein(source: String, target: String, cutoff: Double = 2.5): Double {
        val m = source.length
        val n = target.length
        if (m == 0) return n.toDouble()
        if (n == 0) return m.toDouble()
        if (abs(m - n) > cutoff + 0.5) return cutoff + 1.0

        val dp = Array(m + 1) { DoubleArray(n + 1) }
        for (i in 0..m) dp[i][0] = i.toDouble()
        for (j in 0..n) dp[0][j] = j.toDouble()

        for (i in 1..m) {
            var rowMin = Double.MAX_VALUE
            val sc = source[i - 1]
            for (j in 1..n) {
                val tc = target[j - 1]
                val subCost = when {
                    sc == tc -> 0.0
                    keyDistance(sc, tc) <= 1.15 -> 0.45
                    keyDistance(sc, tc) <= 1.65 -> 0.72
                    else -> 1.0
                }
                val delCost = if (i > 1 && sc == source[i - 2]) 0.45 else 1.0
                val insCost = if (j > 1 && tc == target[j - 2]) 0.55 else 1.0

                var best = min(
                    min(dp[i - 1][j] + delCost, dp[i][j - 1] + insCost),
                    dp[i - 1][j - 1] + subCost,
                )

                // Adjacent transposition (e.g. "teh" -> "the")
                if (i > 1 && j > 1 && sc == target[j - 2] && source[i - 2] == tc) {
                    best = min(best, dp[i - 2][j - 2] + 0.50)
                }

                dp[i][j] = best
                if (best < rowMin) rowMin = best
            }
            if (rowMin > cutoff + 0.5) {
                return cutoff + 1.0
            }
        }
        return dp[m][n]
    }

    private enum class CaseStyle { LOWER, TITLE, UPPER }

    private fun detectCaseStyle(raw: String): CaseStyle = when {
        raw.length > 1 && raw.all { !it.isLetter() || it.isUpperCase() } -> CaseStyle.UPPER
        raw.firstOrNull()?.isUpperCase() == true -> CaseStyle.TITLE
        else -> CaseStyle.LOWER
    }

    private fun applyCaseStyle(word: String, style: CaseStyle): String {
        if (word == "i" || word.startsWith("i'")) {
            return word.replaceFirstChar { it.uppercaseChar() }
        }
        return when (style) {
            CaseStyle.LOWER -> word
            CaseStyle.UPPER -> word.uppercase(Locale.US)
            CaseStyle.TITLE -> word.replaceFirstChar { it.uppercaseChar() }
        }
    }

    private fun loadDefaultBigrams() {
        val pairs = mapOf(
            "i" to listOf("am", "have", "think", "will", "just", "was", "need"),
            "you" to listOf("are", "can", "have", "want", "know", "need"),
            "we" to listOf("are", "can", "have", "should", "will", "need"),
            "they" to listOf("are", "have", "will", "were", "can"),
            "it" to listOf("is", "was", "will", "works", "looks", "seems"),
            "that" to listOf("is", "was", "would", "looks", "makes"),
            "this" to listOf("is", "was", "looks", "works", "week"),
            "thank" to listOf("you", "god", "goodness"),
            "thanks" to listOf("for", "so", "a", "again"),
            "let" to listOf("me", "us", "you", "them"),
            "can" to listOf("you", "we", "i", "be", "help"),
            "could" to listOf("you", "we", "be", "have"),
            "would" to listOf("you", "be", "like", "love", "have"),
            "looking" to listOf("forward", "for", "at", "good"),
            "good" to listOf("morning", "night", "luck", "idea", "job"),
            "on" to listOf("the", "my", "your", "this", "time"),
            "in" to listOf("the", "a", "my", "this", "time"),
            "for" to listOf("the", "you", "me", "a", "now"),
            "to" to listOf("the", "be", "do", "get", "go", "make", "see"),
            "at" to listOf("the", "work", "home", "all", "least"),
            "with" to listOf("the", "you", "me", "my", "this"),
            "have" to listOf("a", "to", "been", "the", "you"),
            "going" to listOf("to", "be", "home", "out"),
            "want" to listOf("to", "some", "the", "a"),
            "need" to listOf("to", "a", "the", "some", "help"),
            "please" to listOf("let", "send", "check", "make", "call"),
            "see" to listOf("you", "the", "if", "what"),
            "sounds" to listOf("good", "great", "like", "awesome"),
            "no" to listOf("problem", "worries", "way", "need"),
            "happy" to listOf("to", "birthday", "friday", "new"),
            "how" to listOf("are", "is", "do", "about", "much"),
            "what" to listOf("is", "are", "do", "about", "time"),
            "where" to listOf("is", "are", "did", "can"),
            "when" to listOf("you", "we", "is", "are", "will"),
            "do" to listOf("you", "not", "it", "this", "we"),
            "don't" to listOf("know", "think", "worry", "want", "have"),
            "i'm" to listOf("going", "not", "just", "on", "here", "ready"),
            "let's" to listOf("go", "do", "meet", "get", "see"),
        )
        for ((prev, nexts) in pairs) {
            val map = bigrams.getOrPut(prev) { HashMap() }
            nexts.forEachIndexed { idx, w ->
                map[w] = 100 - idx * 12
            }
        }
    }

    companion object {
        private val QWERTY_COORDS: Map<Char, Pair<Double, Double>> = mapOf(
            'q' to (0.0 to 0.0), 'w' to (1.0 to 0.0), 'e' to (2.0 to 0.0), 'r' to (3.0 to 0.0),
            't' to (4.0 to 0.0), 'y' to (5.0 to 0.0), 'u' to (6.0 to 0.0), 'i' to (7.0 to 0.0),
            'o' to (8.0 to 0.0), 'p' to (9.0 to 0.0),
            'a' to (0.3 to 1.0), 's' to (1.3 to 1.0), 'd' to (2.3 to 1.0), 'f' to (3.3 to 1.0),
            'g' to (4.3 to 1.0), 'h' to (5.3 to 1.0), 'j' to (6.3 to 1.0), 'k' to (7.3 to 1.0),
            'l' to (8.3 to 1.0),
            'z' to (0.8 to 2.0), 'x' to (1.8 to 2.0), 'c' to (2.8 to 2.0), 'v' to (3.8 to 2.0),
            'b' to (4.8 to 2.0), 'n' to (5.8 to 2.0), 'm' to (6.8 to 2.0),
        )

        fun keyDistance(a: Char, b: Char): Double {
            if (a == b) return 0.0
            val pa = QWERTY_COORDS[a] ?: return 2.5
            val pb = QWERTY_COORDS[b] ?: return 2.5
            return hypot(pa.first - pb.first, pa.second - pb.second)
        }
    }
}
