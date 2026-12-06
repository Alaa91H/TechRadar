package com.techradar.core

import com.techradar.core.offer.DateHints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DateHintsTest {

    private val now = Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()

    @Test
    fun `reads an ISO deadline from offer text`() {
        val deadline = DateHints.findDeadline("Free tier for developers until 2026-12-31", now)
        assertNotNull(deadline)
        val date = Instant.ofEpochMilli(deadline!!).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 31), date)
    }

    @Test
    fun `reads a spelled out deadline`() {
        assertNotNull(DateHints.findDeadline("Offer expires 31 December 2026", now))
        assertNotNull(DateHints.parseDate("December 31, 2026", now))
    }

    @Test
    fun `text without a deadline cue produces nothing`() {
        assertNull(DateHints.findDeadline("Free tier for developers, no key required", now))
    }

    @Test
    fun `deadlines far in the past are rejected`() {
        assertNull(DateHints.parseDate("2020-01-01", now))
    }

    @Test
    fun `date only fragment is parsed at end of day`() {
        val timestamp = DateHints.parseDate("2026-12-31", now)
        assertNotNull(timestamp)
        val end = DateHints.format(timestamp!!)
        assertEquals("2026-12-31", end)
    }
}
