package com.techradar.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** UI copy in Arabic or English, driven by the reader's UI language setting. */
class AppStrings(val language: String) {

    val isArabic: Boolean = language.startsWith("ar")

    fun p(ar: String, en: String): String = if (isArabic) ar else en

    fun timeAgo(publishedAt: Long, now: Long = System.currentTimeMillis()): String {
        val delta = (now - publishedAt).coerceAtLeast(0)
        val minute = 60_000L
        val hour = 60 * minute
        val day = 24 * hour
        return when {
            delta < minute -> p("الآن", "now")
            delta < hour -> p("${delta / minute} د", "${delta / minute}m")
            delta < day -> p("${delta / hour} س", "${delta / hour}h")
            delta < 30 * day -> p("${delta / day} ي", "${delta / day}d")
            else -> p("${delta / (30 * day)} شهر", "${delta / (30 * day)}mo")
        }
    }

    fun shortDate(timestamp: Long): String =
        SimpleDateFormat("d MMM yyyy", if (isArabic) Locale.forLanguageTag("ar") else Locale.US)
            .format(Date(timestamp))

    fun clock(hour: Int, minute: Int = 0): String = "%02d:%02d".format(hour, minute)

    fun remaining(ms: Long): String {
        val days = ms / (24 * 60 * 60 * 1000)
        val hours = (ms % (24 * 60 * 60 * 1000)) / (60 * 60 * 1000)
        return when {
            days > 0 -> p("$days يوم", "${days}d")
            hours > 0 -> p("$hours ساعة", "${hours}h")
            else -> p("أقل من ساعة", "<1h")
        }
    }

    fun languageName(code: String): String = when (code) {
        "ar" -> p("العربية", "Arabic")
        "en" -> p("الإنجليزية", "English")
        "fr" -> p("الفرنسية", "French")
        "de" -> p("الألمانية", "German")
        "es" -> p("الإسبانية", "Spanish")
        "ru" -> p("الروسية", "Russian")
        "zh" -> p("الصينية", "Chinese")
        "ja" -> p("اليابانية", "Japanese")
        "ko" -> p("الكورية", "Korean")
        "tr" -> p("التركية", "Turkish")
        "pt" -> p("البرتغالية", "Portuguese")
        "hi" -> p("الهندية", "Hindi")
        "it" -> p("الإيطالية", "Italian")
        else -> code.uppercase()
    }

    fun kindLabel(kind: String): String = when (kind) {
        "RELEASE" -> p("إصدار", "release")
        "REPOSITORY" -> p("مشروع", "project")
        "VULNERABILITY" -> p("ثغرة", "vulnerability")
        "OFFER" -> p("عرض", "offer")
        "PRODUCT" -> p("منتج", "product")
        "RESEARCH" -> p("بحث", "research")
        "DISCUSSION" -> p("نقاش", "discussion")
        else -> p("خبر", "news")
    }

    fun reliabilityLabel(name: String): String = when (name) {
        "OFFICIAL" -> p("رسمي", "official")
        "ESTABLISHED" -> p("موثوق", "established")
        "COMMUNITY" -> p("مجتمع", "community")
        else -> p("غير مؤكد", "unverified")
    }

    fun offerStateLabel(state: String): String = when (state) {
        "AVAILABLE" -> p("متاح", "available")
        "ENDING_SOON" -> p("ينتهي قريباً", "ending soon")
        "UPCOMING" -> p("قريباً", "upcoming")
        "ENDED" -> p("منتهٍ", "ended")
        else -> p("غير مؤكد", "unverified")
    }

    companion object {
        val languages = listOf("ar", "en", "fr", "de", "es", "ru", "zh", "ja", "tr", "pt")
    }
}
