package com.techradar.core.translate

/**
 * Script and function-word based language detection. Good enough to decide whether a
 * translation is needed and which source language to send to the provider; the original
 * text is always kept, so a wrong guess only costs a retry.
 */
object LanguageDetector {

    private val arabicRange = '\u0600'..'\u06FF'
    private val hebrewRange = '\u0590'..'\u05FF'
    private val cyrillicRange = '\u0400'..'\u04FF'
    private val greekRange = '\u0370'..'\u03FF'
    private val devanagariRange = '\u0900'..'\u097F'
    private val thaiRange = '\u0E00'..'\u0E7F'
    private val hiraganaRange = '\u3040'..'\u309F'
    private val katakanaRange = '\u30A0'..'\u30FF'
    private val hangulRange = '\uAC00'..'\uD7AF'

    private val stopwords: Map<String, Set<String>> = mapOf(
        "en" to setOf("the", "and", "for", "with", "that", "this", "from", "have", "will", "new"),
        "ar" to setOf("في", "من", "على", "إلى", "التي", "هذا", "مع", "عن", "أن", "تم"),
        "es" to setOf("el", "la", "los", "las", "para", "con", "una", "por", "del", "que"),
        "fr" to setOf("le", "la", "les", "des", "pour", "avec", "une", "dans", "est", "sur"),
        "de" to setOf("der", "die", "das", "und", "für", "mit", "eine", "ist", "auf", "den"),
        "pt" to setOf("o", "a", "os", "as", "para", "com", "uma", "por", "do", "que"),
        "it" to setOf("il", "la", "gli", "per", "con", "una", "del", "che", "sono", "nel"),
        "nl" to setOf("de", "het", "een", "van", "voor", "met", "dat", "op", "zijn", "niet"),
        "tr" to setOf("ve", "bir", "için", "ile", "bu", "olarak", "daha", "gibi", "çok", "ama"),
        "id" to setOf("dan", "yang", "untuk", "dengan", "ini", "dari", "pada", "adalah", "akan", "tidak"),
    )

    fun detect(text: String, hint: String? = null): String {
        val sample = text.take(1200)
        if (sample.isBlank()) return hint ?: "en"

        var arabic = 0
        var hebrew = 0
        var cyrillic = 0
        var greek = 0
        var devanagari = 0
        var thai = 0
        var hiragana = 0
        var katakana = 0
        var hangul = 0
        var han = 0
        var latin = 0
        for (char in sample) {
            when (char) {
                in arabicRange -> arabic++
                in hebrewRange -> hebrew++
                in cyrillicRange -> cyrillic++
                in greekRange -> greek++
                in devanagariRange -> devanagari++
                in thaiRange -> thai++
                in hiraganaRange -> hiragana++
                in katakanaRange -> katakana++
                in hangulRange -> hangul++
                in '\u4E00'..'\u9FFF' -> han++
                else -> if (char.isLetter()) latin++
            }
        }
        val letters = arabic + hebrew + cyrillic + greek + devanagari + thai + hiragana + katakana + hangul + han + latin
        if (letters < 8) return hint ?: "en"
        fun share(count: Int) = count.toDouble() / letters

        when {
            share(arabic) > 0.35 -> return "ar"
            share(hebrew) > 0.35 -> return "he"
            share(cyrillic) > 0.35 -> return "ru"
            share(greek) > 0.35 -> return "el"
            share(devanagari) > 0.35 -> return "hi"
            share(thai) > 0.35 -> return "th"
            share(hangul) > 0.25 -> return "ko"
            share(hiragana) + share(katakana) > 0.08 -> return "ja"
            share(han) > 0.30 -> return "zh"
        }

        val words = sample.lowercase().split(Regex("[^\\p{L}']+")).filter { it.isNotBlank() }.take(400)
        if (words.isEmpty()) return hint ?: "en"
        val scores = stopwords.mapValues { (_, dictionary) -> words.count { it in dictionary } }
        val best = scores.maxByOrNull { it.value } ?: return hint ?: "en"
        return if (best.value >= 2) best.key else hint ?: "en"
    }
}
