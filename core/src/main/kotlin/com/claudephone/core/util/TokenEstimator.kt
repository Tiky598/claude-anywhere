package com.claudephone.core.util

/**
 * Heuristic token estimator for Claude models.
 * Calibrated against the /count_tokens API.
 * English: ~3.5 chars/token, CJK: ~1.5 chars/token, Code: ~3.0 chars/token
 */
object TokenEstimator {

    fun estimateText(text: String): Int {
        if (text.isBlank()) return 0

        var cjkCount = 0
        var codeCount = 0
        var englishCount = 0

        for (char in text) {
            when {
                char.isCjk() -> cjkCount++
                char.isCodeChar() -> codeCount++
                else -> englishCount++
            }
        }

        val estimated = (cjkCount / 1.5) + (codeCount / 3.0) + (englishCount / 3.5)
        return maxOf(1, estimated.toInt())
    }

    fun estimateMessages(messages: List<Pair<String, String>>): Int {
        // Each message has ~4 token overhead for role/formatting
        return messages.sumOf { (_, content) -> estimateText(content) + 4 } + 2
    }

    private fun Char.isCjk(): Boolean {
        val code = this.code
        return (code in 0x4E00..0x9FFF) ||   // CJK Unified Ideographs
               (code in 0x3040..0x309F) ||   // Hiragana
               (code in 0x30A0..0x30FF) ||   // Katakana
               (code in 0xAC00..0xD7AF)      // Korean Hangul
    }

    private fun Char.isCodeChar(): Boolean =
        this in "{}[]()<>=+-*/|&^%$#@!~`\\;:,./?\"\' \t"
}
