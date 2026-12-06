package com.techradar.core

import com.techradar.core.text.WordScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordScanTest {

    @Test
    fun `single tokens need ASCII word boundaries`() {
        assertTrue(WordScan.contains("openai ships gpt-5 today", "gpt"))
        assertTrue(WordScan.contains("5g networks arrive", "5g"))
        assertFalse(WordScan.contains("the 5ghz band", "5g"))
        // "ai" only appears inside other words here.
        assertFalse(WordScan.contains("a fair maiden said", "ai"))
    }

    @Test
    fun `phrases match as substrings so plurals still count`() {
        assertTrue(WordScan.contains("long context windows shipped", "context window"))
        assertTrue(WordScan.contains("gpt-4o mini is here", "gpt-4o"))
    }

    @Test
    fun `hits are capped so one repeated word cannot dominate`() {
        assertEquals(2, WordScan.hits("ai ai ai ai", "ai"))
        assertEquals(1, WordScan.hits("ai ai ai", "ai", cap = 1))
        assertEquals(0, WordScan.hits("something else", "ai"))
    }
}
