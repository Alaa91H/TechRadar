package com.techradar.core.offer

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Reads a deadline out of free text. Only used when the text explicitly says the offer
 * ends, expires or is valid until a date — no deadline is ever inferred from silence.
 */
object DateHints {

    private val monthNumbers = mapOf(
        "jan" to 1, "january" to 1,
        "feb" to 2, "february" to 2,
        "mar" to 3, "march" to 3,
        "apr" to 4, "april" to 4,
        "may" to 5,
        "jun" to 6, "june" to 6,
        "jul" to 7, "july" to 7,
        "aug" to 8, "august" to 8,
        "sep" to 9, "sept" to 9, "september" to 9,
        "oct" to 10, "october" to 10,
        "nov" to 11, "november" to 11,
        "dec" to 12, "december" to 12,
    )

    private val deadlineCue = Regex(
        """(?i)\b(until|till|ends?|ending|through|before|expires?|valid\s+until|deadline)\b[^.\n]{0,30}""",
    )
    private val isoPattern = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
    private val dayMonthYear = Regex("""\b(\d{1,2})\s+([A-Za-z]{3,9})\.?,?\s+(\d{4})\b""")
    private val monthDayYear = Regex("""\b([A-Za-z]{3,9})\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b""")
    private val dayMonth = Regex("""\b(\d{1,2})\s+([A-Za-z]{3,9})\b""")

    fun findDeadline(text: String, now: Long): Long? {
        val cue = deadlineCue.find(text)?.value ?: return null
        return parseDate(cue, now)
    }

    fun parseDate(fragment: String, now: Long): Long? {
        val today = LocalDate.ofInstant(java.time.Instant.ofEpochMilli(now), ZoneOffset.UTC)
        isoPattern.find(fragment)?.let { match ->
            val (year, month, day) = match.destructured
            return buildDate(year.toIntOrNull(), month.toIntOrNull(), day.toIntOrNull(), today)
        }
        dayMonthYear.find(fragment)?.let { match ->
            val (day, monthName, year) = match.destructured
            val month = monthNumbers[monthName.lowercase()] ?: return@let
            return buildDate(year.toIntOrNull(), month, day.toIntOrNull(), today)
        }
        monthDayYear.find(fragment)?.let { match ->
            val (monthName, day, year) = match.destructured
            val month = monthNumbers[monthName.lowercase()] ?: return@let
            return buildDate(year.toIntOrNull(), month, day.toIntOrNull(), today)
        }
        dayMonth.find(fragment)?.let { match ->
            val (day, monthName) = match.destructured
            val month = monthNumbers[monthName.lowercase()] ?: return@let
            return buildDate(today.year, month, day.toIntOrNull(), today)
        }
        return null
    }

    private fun buildDate(year: Int?, month: Int?, day: Int?, today: LocalDate): Long? {
        if (year == null || month == null || day == null) return null
        val date = try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeParseException) {
            return null
        } catch (_: java.time.DateTimeException) {
            return null
        }
        // A deadline more than a year away or already two days past is not a real hint.
        val startOfDay = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        if (startOfDay < today.minusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()) return null
        if (startOfDay > today.plusYears(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()) return null
        // End of the stated day, so the offer stays valid through it.
        return LocalDateTime.of(date, java.time.LocalTime.MAX).toInstant(ZoneOffset.UTC).toEpochMilli()
    }

    /** Exposed for tests and for parsing "5 Dec 2026 18:00" style text. */
    fun format(timestamp: Long): String =
        LocalDate.ofInstant(java.time.Instant.ofEpochMilli(timestamp), ZoneOffset.UTC)
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
}
