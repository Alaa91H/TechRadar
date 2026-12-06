package com.techradar.core.text

/**
 * Occurrence counting without regular expressions.
 *
 * The classifier runs every keyword of every topic against every headline and summary, so
 * compiling a [Regex] per keyword per item was the single largest cost in a sync.
 *
 * Two rules, both the ones the old patterns had:
 *  - single tokens ("gpt", "5g") must sit on ASCII word boundaries, so "ai" never matches
 *    inside "said";
 *  - phrases ("reasoning model", "gpt-4o") are matched as plain substrings, so a plural
 *    like "context windows" still counts for "context window".
 */
object WordScan {

    /** Counts non-overlapping matches, stopping at [cap] so one word cannot dominate. */
    fun hits(haystack: String, needle: String, cap: Int = 2): Int {
        if (needle.isEmpty() || haystack.isEmpty() || cap <= 0) return 0
        return if (isPhrase(needle)) countPhrase(haystack, needle, cap) else countWord(haystack, needle, cap)
    }

    fun contains(haystack: String, needle: String): Boolean = hits(haystack, needle, 1) > 0

    private fun isPhrase(needle: String): Boolean =
        needle.any { it == ' ' || it == '-' || it == '/' || it == '.' }

    private fun countPhrase(haystack: String, needle: String, cap: Int): Int {
        var from = 0
        var count = 0
        while (count < cap) {
            val index = haystack.indexOf(needle, from)
            if (index < 0) break
            count++
            from = index + needle.length
        }
        return count
    }

    private fun countWord(haystack: String, needle: String, cap: Int): Int {
        var from = 0
        var count = 0
        while (count < cap) {
            val index = haystack.indexOf(needle, from)
            if (index < 0) break
            val end = index + needle.length
            val startsClean = index == 0 || !isAsciiAlnum(haystack[index - 1])
            val endsClean = end >= haystack.length || !isAsciiAlnum(haystack[end])
            if (startsClean && endsClean) count++
            from = index + 1
        }
        return count
    }

    private fun isAsciiAlnum(c: Char): Boolean = (c in 'a'..'z') || (c in '0'..'9')
}
