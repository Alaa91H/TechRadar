package com.techradar.core

import com.techradar.core.text.SearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {

    @Test
    fun `splits words, collapses spaces and ignores surrounding punctuation`() {
        assertEquals(listOf("android", "16", "beta"), SearchQuery.terms("  Android   16  beta… "))
        assertEquals(listOf("c++", "gpt-4", ".net"), SearchQuery.terms("C++ GPT-4 .NET"))
        assertEquals(listOf("الذكاء", "الاصطناعي"), SearchQuery.terms("«الذكاء» الاصطناعي؟"))
    }

    @Test
    fun `keeps at most four distinct terms`() {
        val terms = SearchQuery.terms("one two three four five six")
        assertEquals(4, terms.size)
        assertEquals(listOf("one", "two", "three", "four"), terms)
    }

    @Test
    fun `blank query has no terms`() {
        assertEquals("", SearchQuery.normalize("   "))
        assertTrue(SearchQuery.terms("   ").isEmpty())
    }
}
