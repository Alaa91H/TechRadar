package com.techradar.core.text

/**
 * Turns a raw search box value into the tokens the feed query can require. Search used to
 * be one substring match; readers now get all words, independent of punctuation, capped at
 * four terms so the SQL stays bounded.
 */
object SearchQuery {

    const val MAX_TERMS = 4

    /** Leading/trailing punctuation is noise around a word, not part of it. */
    private const val EDGE = ".,;:!?()[]{}<>\"'“”‘’«»،؛؟…"

    fun normalize(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    fun terms(raw: String): List<String> {
        val normalized = normalize(raw)
        if (normalized.isEmpty()) return emptyList()
        return normalized.split(' ')
            // Keep a leading dot so product names such as .NET still match; a trailing
            // sentence dot is punctuation and can go.
            .map { token -> token.trimStart { it in EDGE && it != '.' }.trimEnd { it in EDGE } }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TERMS)
    }
}
